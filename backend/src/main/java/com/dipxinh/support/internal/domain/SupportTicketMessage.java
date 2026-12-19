package com.dipxinh.support.internal.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SupportTicketMessage(
    UUID id,
    UUID ticketId,
    UUID senderUserId,
    String senderRole,
    String body,
    List<String> attachments,
    boolean internalNote,
    Instant createdAt
) {
    public static final String ROLE_SHOP_MEMBER = "SHOP_MEMBER";
    public static final String ROLE_PLATFORM_ADMIN = "PLATFORM_ADMIN";
}
