package com.dipxinh.notification.internal.application.service;

import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.notification.internal.infrastructure.entity.OutboxEventEntity;
import com.dipxinh.notification.internal.infrastructure.repository.SpringDataOutboxEventRepository;
import com.dipxinh.shared.event.EmailOutboxRequestEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class DefaultEmailOutboxApi implements EmailOutboxApi {

    private final SpringDataOutboxEventRepository outboxRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DefaultEmailOutboxApi(
        SpringDataOutboxEventRepository outboxRepo,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.outboxRepo = outboxRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void enqueueEmail(
        UUID shopId,
        String eventType,
        UUID aggregateId,
        String toEmail,
        String subject,
        String htmlBody,
        String textBody
    ) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("toEmail", toEmail.trim());
        payload.put("subject", subject != null ? subject : "Thông báo từ DịpXinh");
        payload.put("htmlBody", htmlBody != null ? htmlBody : "");
        payload.put("textBody", textBody != null ? textBody : "");

        String jsonPayload = objectMapper.writeValueAsString(payload);
        OutboxEventEntity event = new OutboxEventEntity(
            shopId,
            eventType != null ? eventType : "EMAIL_NOTIFICATION",
            aggregateId,
            jsonPayload,
            Instant.now(clock)
        );
        outboxRepo.save(event);
    }

    @EventListener
    @Transactional
    public void onEmailOutboxRequest(EmailOutboxRequestEvent event) {
        enqueueEmail(
            event.shopId(),
            event.eventType(),
            event.aggregateId(),
            event.toEmail(),
            event.subject(),
            event.htmlBody(),
            event.textBody()
        );
    }
}
