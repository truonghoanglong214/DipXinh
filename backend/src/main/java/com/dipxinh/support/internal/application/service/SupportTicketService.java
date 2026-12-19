package com.dipxinh.support.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.application.port.out.SupportMediaStoragePort;
import com.dipxinh.support.internal.application.port.out.SupportTicketMessageRepository;
import com.dipxinh.support.internal.application.port.out.SupportTicketRepository;
import com.dipxinh.support.internal.domain.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SupportTicketService {

    private static final int MAX_TICKETS_PER_DAY = 10;
    private static final int MAX_ATTACHMENTS = 3;
    private static final long MAX_MEDIA_BYTES = 5L * 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record CreateTicketCommand(
        TicketCategory category,
        TicketPriority priority,
        String subject,
        String description,
        String pageUrl,
        List<String> attachments
    ) {}

    public record TicketDetailResult(
        SupportTicket ticket,
        String shopName,
        String shopSlug,
        List<SupportTicketMessage> messages
    ) {}

    public record TicketSummaryResult(
        SupportTicket ticket,
        String shopName,
        String shopSlug
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final SupportTicketRepository ticketRepository;
    private final SupportTicketMessageRepository messageRepository;
    private final SupportMediaStoragePort mediaStoragePort;
    private final AiServicePort aiServicePort;
    private final ShopNotificationApi shopNotificationApi;
    private final EmailOutboxApi emailOutboxApi;
    private final String platformAdminEmails;
    private final Clock clock;

    public SupportTicketService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        SupportTicketRepository ticketRepository,
        SupportTicketMessageRepository messageRepository,
        SupportMediaStoragePort mediaStoragePort,
        AiServicePort aiServicePort,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        @Value("${app.security.platform-admin-emails:}") String platformAdminEmails,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.ticketRepository = ticketRepository;
        this.messageRepository = messageRepository;
        this.mediaStoragePort = mediaStoragePort;
        this.aiServicePort = aiServicePort;
        this.shopNotificationApi = shopNotificationApi;
        this.emailOutboxApi = emailOutboxApi;
        this.platformAdminEmails = platformAdminEmails;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TicketSummaryResult> listShopTickets(UUID shopId, UUID actorUserId, TicketStatus status) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);
        return ticketRepository.findAllByShopId(shopId, status).stream()
            .map(t -> new TicketSummaryResult(t, shop.name(), shop.slug()))
            .toList();
    }

    @Transactional
    public TicketDetailResult createShopTicket(UUID shopId, UUID actorUserId, CreateTicketCommand cmd) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);

        Instant now = Instant.now(clock);
        long last24h = ticketRepository.countByShopIdSince(shopId, now.minus(24, ChronoUnit.HOURS));
        if (last24h >= MAX_TICKETS_PER_DAY) {
            throw new TooManyRequestsException("TICKET_RATE_LIMIT", "Cửa hàng đã gửi tối đa " + MAX_TICKETS_PER_DAY + " yêu cầu trong 24 giờ.");
        }

        String subject = requireTrimmed(cmd.subject(), 200, "INVALID_SUBJECT", "Tiêu đề yêu cầu không hợp lệ (tối đa 200 ký tự)");
        String description = requireTrimmed(cmd.description(), 4000, "INVALID_DESCRIPTION", "Mô tả chi tiết không hợp lệ");
        List<String> attachments = sanitizeAttachments(cmd.attachments());
        String pageUrl = cmd.pageUrl() != null && !cmd.pageUrl().isBlank()
            ? cmd.pageUrl().trim().substring(0, Math.min(500, cmd.pageUrl().trim().length()))
            : null;

        UUID ticketId = UUID.randomUUID();
        String code = generateTicketCode(now);
        AiTriageStatus initialTriage = aiServicePort.isEnabled() ? AiTriageStatus.PENDING : AiTriageStatus.SKIPPED;

        SupportTicket ticket = new SupportTicket(
            ticketId,
            code,
            shopId,
            actorUserId,
            cmd.category() != null ? cmd.category() : TicketCategory.OTHER,
            cmd.priority() != null ? cmd.priority() : TicketPriority.MEDIUM,
            TicketStatus.OPEN,
            subject,
            description,
            pageUrl,
            attachments,
            initialTriage,
            0,
            now,
            null,
            null,
            null,
            null,
            now,
            now
        );
        SupportTicket saved = ticketRepository.save(ticket);

        notifyPlatformAdminsByEmail(shop, saved);
        return new TicketDetailResult(saved, shop.name(), shop.slug(), List.of());
    }

    @Transactional(readOnly = true)
    public TicketDetailResult getShopTicket(UUID shopId, UUID actorUserId, UUID ticketId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);
        SupportTicket ticket = ticketRepository.findByShopIdAndId(shopId, ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));
        // STRICT: NEVER include internal admin notes on shop-facing API
        List<SupportTicketMessage> messages = messageRepository.findAllByTicketId(ticketId, false);
        return new TicketDetailResult(ticket, shop.name(), shop.slug(), messages);
    }

    @Transactional
    public SupportTicketMessage addShopMessage(
        UUID shopId,
        UUID actorUserId,
        UUID ticketId,
        String body,
        List<String> attachments
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        SupportTicket ticket = ticketRepository.findByShopIdAndId(shopId, ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));
        if (ticket.status() == TicketStatus.CLOSED) {
            throw new BusinessRuleException("TICKET_CLOSED", "Yêu cầu này đã đóng. Vui lòng tạo yêu cầu mới nếu cần thêm hỗ trợ.");
        }

        String text = requireTrimmed(body, 4000, "INVALID_MESSAGE", "Nội dung phản hồi không hợp lệ");
        Instant now = Instant.now(clock);
        SupportTicketMessage saved = messageRepository.save(new SupportTicketMessage(
            UUID.randomUUID(),
            ticketId,
            actorUserId,
            SupportTicketMessage.ROLE_SHOP_MEMBER,
            text,
            sanitizeAttachments(attachments),
            false,
            now
        ));

        TicketStatus nextStatus = ticket.status() == TicketStatus.WAITING_SHOP ? TicketStatus.OPEN : ticket.status();
        ticketRepository.save(copyWithStatus(ticket, nextStatus, ticket.priority(), ticket.assignedAdminUserId(), now));
        return saved;
    }

    public UploadedSupportMedia uploadSupportMedia(UUID shopId, UUID actorUserId, String contentType, byte[] bytes) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        return mediaStoragePort.storeSupportImage(shopId, contentType, bytes, MAX_MEDIA_BYTES);
    }

    // ---- Platform Admin Operations ----

    @Transactional(readOnly = true)
    public List<TicketSummaryResult> listPlatformTickets(
        UUID adminUserId,
        TicketStatus status,
        TicketPriority priority,
        UUID shopId,
        String search
    ) {
        tenantGuard.requirePlatformAdmin(adminUserId);
        Map<UUID, ShopDirectory.ShopOperationalInfo> shopCache = new HashMap<>();
        return ticketRepository.findAllForPlatform(status, priority, shopId, search).stream()
            .map(t -> {
                var shop = shopCache.computeIfAbsent(t.shopId(), id -> shopDirectory.findOperationalInfoByShopId(id).orElse(null));
                return new TicketSummaryResult(t, shop != null ? shop.name() : "Shop", shop != null ? shop.slug() : "");
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public TicketDetailResult getPlatformTicket(UUID adminUserId, UUID ticketId) {
        tenantGuard.requirePlatformAdmin(adminUserId);
        SupportTicket ticket = ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));
        var shop = shopDirectory.findOperationalInfoByShopId(ticket.shopId()).orElse(null);
        List<SupportTicketMessage> messages = messageRepository.findAllByTicketId(ticketId, true);
        return new TicketDetailResult(ticket, shop != null ? shop.name() : "Shop", shop != null ? shop.slug() : "", messages);
    }

    @Transactional
    public SupportTicketMessage addPlatformMessage(
        UUID adminUserId,
        UUID ticketId,
        String body,
        List<String> attachments,
        boolean internalNote
    ) {
        tenantGuard.requirePlatformAdmin(adminUserId);
        SupportTicket ticket = ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));

        String text = requireTrimmed(body, 4000, "INVALID_MESSAGE", "Nội dung phản hồi không hợp lệ");
        Instant now = Instant.now(clock);
        SupportTicketMessage saved = messageRepository.save(new SupportTicketMessage(
            UUID.randomUUID(),
            ticketId,
            adminUserId,
            SupportTicketMessage.ROLE_PLATFORM_ADMIN,
            text,
            sanitizeAttachments(attachments),
            internalNote,
            now
        ));

        if (!internalNote) {
            TicketStatus nextStatus = (ticket.status() == TicketStatus.OPEN || ticket.status() == TicketStatus.IN_PROGRESS)
                ? TicketStatus.WAITING_SHOP
                : ticket.status();
            UUID assigned = ticket.assignedAdminUserId() != null ? ticket.assignedAdminUserId() : adminUserId;
            ticketRepository.save(copyWithStatus(ticket, nextStatus, ticket.priority(), assigned, now));

            shopNotificationApi.notifyShopStaff(
                ticket.shopId(),
                "SUPPORT_TICKET_REPLIED",
                ticket.id(),
                Map.of(
                    "ticketCode", ticket.ticketCode(),
                    "subject", ticket.subject(),
                    "messagePreview", text.length() > 140 ? text.substring(0, 140) : text
                )
            );
        }
        return saved;
    }

    @Transactional
    public SupportTicket updatePlatformTicketStatus(
        UUID adminUserId,
        UUID ticketId,
        TicketStatus newStatus,
        TicketPriority newPriority
    ) {
        tenantGuard.requirePlatformAdmin(adminUserId);
        SupportTicket ticket = ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));
        TicketStatus status = newStatus != null ? newStatus : ticket.status();
        TicketPriority priority = newPriority != null ? newPriority : ticket.priority();
        UUID assigned = ticket.assignedAdminUserId() != null ? ticket.assignedAdminUserId() : adminUserId;
        return ticketRepository.save(copyWithStatus(ticket, status, priority, assigned, Instant.now(clock)));
    }

    @Transactional
    public SupportTicket retriageTicket(UUID adminUserId, UUID ticketId) {
        tenantGuard.requirePlatformAdmin(adminUserId);
        SupportTicket ticket = ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ"));
        Instant now = Instant.now(clock);
        SupportTicket reset = new SupportTicket(
            ticket.id(),
            ticket.ticketCode(),
            ticket.shopId(),
            ticket.createdByUserId(),
            ticket.category(),
            ticket.priority(),
            ticket.status(),
            ticket.subject(),
            ticket.description(),
            ticket.pageUrl(),
            ticket.attachments(),
            aiServicePort.isEnabled() ? AiTriageStatus.PENDING : AiTriageStatus.SKIPPED,
            0,
            now,
            ticket.aiTriageResult(),
            ticket.assignedAdminUserId(),
            ticket.resolvedAt(),
            ticket.closedAt(),
            ticket.createdAt(),
            now
        );
        return ticketRepository.save(reset);
    }

    private SupportTicket copyWithStatus(
        SupportTicket t,
        TicketStatus status,
        TicketPriority priority,
        UUID assignedAdminUserId,
        Instant now
    ) {
        Instant resolvedAt = status == TicketStatus.RESOLVED
            ? (t.resolvedAt() != null ? t.resolvedAt() : now)
            : t.resolvedAt();
        Instant closedAt = status == TicketStatus.CLOSED
            ? (t.closedAt() != null ? t.closedAt() : now)
            : t.closedAt();
        return new SupportTicket(
            t.id(), t.ticketCode(), t.shopId(), t.createdByUserId(),
            t.category(), priority, status, t.subject(), t.description(),
            t.pageUrl(), t.attachments(), t.aiTriageStatus(), t.aiTriageAttempts(),
            t.aiTriageNextAttemptAt(), t.aiTriageResult(), assignedAdminUserId,
            resolvedAt, closedAt, t.createdAt(), now
        );
    }

    private void notifyPlatformAdminsByEmail(ShopDirectory.ShopOperationalInfo shop, SupportTicket ticket) {
        if (platformAdminEmails == null || platformAdminEmails.isBlank()) {
            return;
        }
        String firstAdmin = Arrays.stream(platformAdminEmails.split(","))
            .map(String::trim)
            .filter(s -> !s.isBlank())
            .findFirst()
            .orElse(null);
        if (firstAdmin == null) {
            return;
        }
        String subject = "[DịpXinh Support] " + ticket.ticketCode() + " — " + ticket.subject();
        String text = "Cửa hàng: " + shop.name() + " (" + shop.slug() + ")\n"
            + "Danh mục: " + ticket.category() + " | Ưu tiên: " + ticket.priority() + "\n"
            + "Mô tả:\n" + ticket.description();
        emailOutboxApi.enqueueEmail(shop.id(), "SUPPORT_TICKET_CREATED", ticket.id(), firstAdmin, subject, "<pre>" + text.replace("<", "&lt;") + "</pre>", text);
    }

    private ShopDirectory.ShopOperationalInfo requireShop(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    private List<String> sanitizeAttachments(List<String> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }
        return attachments.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(url -> url.startsWith("/uploads/"))
            .distinct()
            .limit(MAX_ATTACHMENTS)
            .toList();
    }

    private String requireTrimmed(String raw, int maxLen, String code, String message) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessRuleException(code, message);
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLen) {
            throw new BusinessRuleException(code, message);
        }
        return trimmed;
    }

    private String generateTicketCode(Instant now) {
        int year = java.time.ZoneOffset.UTC.getRules().getOffset(now).getTotalSeconds() == 0
            ? now.atOffset(java.time.ZoneOffset.UTC).getYear()
            : 2026;
        int rand = 1000 + RANDOM.nextInt(9000);
        return "TK-" + year + "-" + rand + (char) ('A' + RANDOM.nextInt(26));
    }
}
