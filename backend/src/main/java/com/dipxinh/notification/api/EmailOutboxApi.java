package com.dipxinh.notification.api;

import java.util.UUID;

public interface EmailOutboxApi {

    void enqueueEmail(
        UUID shopId,
        String eventType,
        UUID aggregateId,
        String toEmail,
        String subject,
        String htmlBody,
        String textBody
    );
}
