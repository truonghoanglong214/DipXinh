package com.dipxinh.support.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.support.internal.application.dto.AiClientDtos.InlineImage;
import com.dipxinh.support.internal.application.dto.AiClientDtos.TriageRequest;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.application.port.out.ShopDiagnosticsQueryPort;
import com.dipxinh.support.internal.application.port.out.SupportMediaStoragePort;
import com.dipxinh.support.internal.application.port.out.SupportTicketRepository;
import com.dipxinh.support.internal.domain.AiTriageResult;
import com.dipxinh.support.internal.domain.AiTriageStatus;
import com.dipxinh.support.internal.domain.SupportTicket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class AiTicketTriageWorker {

    private static final Logger log = LoggerFactory.getLogger(AiTicketTriageWorker.class);
    private static final int BATCH_SIZE = 5;
    private static final int MAX_ATTEMPTS = 3;
    private static final long MAX_TRIAGE_IMAGE_BYTES = 4L * 1024 * 1024;
    private static final Duration[] BACKOFF = {
        Duration.ofMinutes(1),
        Duration.ofMinutes(5),
        Duration.ofMinutes(15)
    };

    private final SupportTicketRepository ticketRepository;
    private final ShopDirectory shopDirectory;
    private final ShopDiagnosticsQueryPort diagnosticsQueryPort;
    private final SupportMediaStoragePort mediaStoragePort;
    private final AiServicePort aiServicePort;
    private final Clock clock;

    public AiTicketTriageWorker(
        SupportTicketRepository ticketRepository,
        ShopDirectory shopDirectory,
        ShopDiagnosticsQueryPort diagnosticsQueryPort,
        SupportMediaStoragePort mediaStoragePort,
        AiServicePort aiServicePort,
        Clock clock
    ) {
        this.ticketRepository = ticketRepository;
        this.shopDirectory = shopDirectory;
        this.diagnosticsQueryPort = diagnosticsQueryPort;
        this.mediaStoragePort = mediaStoragePort;
        this.aiServicePort = aiServicePort;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 10_000L)
    public void processPendingBatch() {
        if (!aiServicePort.isEnabled()) {
            return;
        }
        Instant now = Instant.now(clock);
        List<SupportTicket> batch = ticketRepository.claimPendingTriageBatch(now, BATCH_SIZE);
        for (SupportTicket ticket : batch) {
            processSingle(ticket, now);
        }
    }

    private void processSingle(SupportTicket ticket, Instant now) {
        try {
            String shopName = shopDirectory.findOperationalInfoByShopId(ticket.shopId())
                .map(ShopDirectory.ShopOperationalInfo::name)
                .orElse("Shop");

            ShopDiagnosticsQueryPort.ShopDiagnosticsSnapshot diag = diagnosticsQueryPort.fetchDiagnostics(ticket.shopId());
            Map<String, Object> diagnosticsMap = new LinkedHashMap<>();
            diagnosticsMap.put("shopStatus", diag.shopStatus());
            diagnosticsMap.put("planCode", diag.planCode());
            diagnosticsMap.put("subscriptionStatus", diag.subscriptionStatus());
            diagnosticsMap.put("failedOutbox24h", diag.failedOutbox24h());
            diagnosticsMap.put("openRentalOrdersCount", diag.openRentalOrdersCount());
            diagnosticsMap.put("openSaleOrdersCount", diag.openSaleOrdersCount());
            diagnosticsMap.put("publishedProductsCount", diag.publishedProductsCount());

            List<InlineImage> images = new ArrayList<>();
            if (ticket.attachments() != null && !ticket.attachments().isEmpty()) {
                mediaStoragePort.readInlineImageIfSafe(ticket.attachments().get(0), MAX_TRIAGE_IMAGE_BYTES)
                    .ifPresent(images::add);
            }

            AiTriageResult result = aiServicePort.triageTicket(new TriageRequest(
                ticket.ticketCode(),
                shopName,
                ticket.category().name(),
                ticket.priority().name(),
                ticket.subject(),
                ticket.description(),
                ticket.pageUrl(),
                diagnosticsMap,
                images
            ));

            ticketRepository.save(new SupportTicket(
                ticket.id(), ticket.ticketCode(), ticket.shopId(), ticket.createdByUserId(),
                ticket.category(), ticket.priority(), ticket.status(), ticket.subject(),
                ticket.description(), ticket.pageUrl(), ticket.attachments(),
                AiTriageStatus.COMPLETED, ticket.aiTriageAttempts() + 1, now, result,
                ticket.assignedAdminUserId(), ticket.resolvedAt(), ticket.closedAt(),
                ticket.createdAt(), now
            ));
        } catch (Exception ex) {
            int attempts = ticket.aiTriageAttempts() + 1;
            AiTriageStatus nextStatus = attempts >= MAX_ATTEMPTS ? AiTriageStatus.FAILED : AiTriageStatus.PENDING;
            Duration wait = BACKOFF[Math.min(attempts - 1, BACKOFF.length - 1)];
            log.warn("AI triage attempt {} failed for ticket {}: {}", attempts, ticket.ticketCode(), ex.getMessage());
            ticketRepository.save(new SupportTicket(
                ticket.id(), ticket.ticketCode(), ticket.shopId(), ticket.createdByUserId(),
                ticket.category(), ticket.priority(), ticket.status(), ticket.subject(),
                ticket.description(), ticket.pageUrl(), ticket.attachments(),
                nextStatus, attempts, now.plus(wait), ticket.aiTriageResult(),
                ticket.assignedAdminUserId(), ticket.resolvedAt(), ticket.closedAt(),
                ticket.createdAt(), now
            ));
        }
    }
}
