package com.dipxinh.notification.internal.application.service;

import com.dipxinh.notification.internal.application.port.out.EmailSenderPort;
import com.dipxinh.notification.internal.infrastructure.entity.OutboxEventEntity;
import com.dipxinh.notification.internal.infrastructure.repository.SpringDataOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class EmailOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(EmailOutboxWorker.class);
    private static final int MAX_ATTEMPTS = 5;

    private final SpringDataOutboxEventRepository outboxRepo;
    private final EmailSenderPort emailSenderPort;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public EmailOutboxWorker(
        SpringDataOutboxEventRepository outboxRepo,
        EmailSenderPort emailSenderPort,
        ObjectMapper objectMapper,
        TransactionTemplate transactionTemplate,
        Clock clock
    ) {
        this.outboxRepo = outboxRepo;
        this.emailSenderPort = emailSenderPort;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 10_000L)
    public void dispatchPendingEmails() {
        transactionTemplate.executeWithoutResult(status -> {
            Instant now = Instant.now(clock);
            List<OutboxEventEntity> batch = outboxRepo.findPendingBatchForUpdate(now);
            for (OutboxEventEntity event : batch) {
                try {
                    JsonNode node = objectMapper.readTree(event.getPayload());
                    String toEmail = node.path("toEmail").asString("");
                    String subject = node.path("subject").asString("Thông báo từ DịpXinh");
                    String htmlBody = node.path("htmlBody").asString("");
                    String textBody = node.path("textBody").asString("");
                    if (!toEmail.isBlank()) {
                        emailSenderPort.send(toEmail, subject, htmlBody, textBody);
                    }
                    event.markPublished(now);
                } catch (Exception ex) {
                    log.warn("Failed dispatching outbox email id={} attempt={}: {}",
                        event.getId(), event.getAttempts() + 1, ex.getMessage());
                    long delayMinutes = switch (event.getAttempts()) {
                        case 0 -> 1L;
                        case 1 -> 5L;
                        case 2 -> 15L;
                        default -> 60L;
                    };
                    event.markRetryOrFailed(now.plus(delayMinutes, ChronoUnit.MINUTES), MAX_ATTEMPTS);
                }
                outboxRepo.save(event);
            }
        });
    }
}
