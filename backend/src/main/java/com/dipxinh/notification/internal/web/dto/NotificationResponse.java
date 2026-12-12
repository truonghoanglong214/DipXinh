package com.dipxinh.notification.internal.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record NotificationResponse(
    UUID id,
    UUID shopId,
    String templateCode,
    String title,
    String message,
    String targetPath,
    String status,
    boolean unread,
    Map<String, Object> payload,
    Instant createdAt
) {
    public record NotificationListResponse(
        long unreadCount,
        List<NotificationResponse> items
    ) {}
}
