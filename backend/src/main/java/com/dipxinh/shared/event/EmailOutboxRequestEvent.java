package com.dipxinh.shared.event;

import java.util.UUID;

public record EmailOutboxRequestEvent(
    UUID shopId,
    String eventType,
    UUID aggregateId,
    String toEmail,
    String subject,
    String htmlBody,
    String textBody
) {
}
