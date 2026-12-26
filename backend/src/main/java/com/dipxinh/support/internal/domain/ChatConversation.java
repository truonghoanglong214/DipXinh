package com.dipxinh.support.internal.domain;

import java.time.Instant;
import java.util.UUID;

public record ChatConversation(
    UUID id,
    UUID shopId,
    UUID customerUserId,
    UUID customerProfileId,
    String visitorTokenHash,
    String guestName,
    String guestPhone,
    String status,
    ChatAiMode aiMode,
    String aiSummary,
    int aiTurnsUsed,
    Instant aiInflightUntil,
    String lastMessagePreview,
    Instant lastMessageAt,
    int unreadForShop,
    int unreadForCustomer,
    Instant createdAt,
    Instant updatedAt
) {
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_RESOLVED = "RESOLVED";

    public ChatConversation(
        UUID id,
        UUID shopId,
        UUID customerUserId,
        UUID customerProfileId,
        String visitorTokenHash,
        String guestName,
        String guestPhone,
        String status,
        ChatAiMode aiMode,
        String aiSummary,
        int aiTurnsUsed,
        String lastMessagePreview,
        Instant lastMessageAt,
        int unreadForShop,
        int unreadForCustomer,
        Instant createdAt,
        Instant updatedAt
    ) {
        this(
            id, shopId, customerUserId, customerProfileId, visitorTokenHash,
            guestName, guestPhone, status, aiMode, aiSummary, aiTurnsUsed,
            null, lastMessagePreview, lastMessageAt, unreadForShop, unreadForCustomer,
            createdAt, updatedAt
        );
    }
}
