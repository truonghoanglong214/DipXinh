package com.dipxinh.reporting.internal.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PlatformSystemDtos {

    private PlatformSystemDtos() {}

    public record SendTestEmailRequest(
        @NotBlank(message = "Email nhận không được để trống")
        @Email(message = "Địa chỉ email không hợp lệ")
        String toEmail
    ) {}

    public record SendTestEmailResponse(
        UUID outboxEventId,
        String toEmail,
        String status
    ) {}

    public record OutboxSummaryResponse(
        long pendingCount,
        long processingCount,
        long publishedCount,
        long failedCount,
        List<OutboxEventItem> items
    ) {}

    public record OutboxEventItem(
        UUID id,
        UUID shopId,
        String eventType,
        String status,
        int attempts,
        Instant createdAt,
        Instant nextAttemptAt,
        Instant publishedAt
    ) {}

    public record AuditLogItem(
        UUID id,
        UUID shopId,
        String shopName,
        UUID actorUserId,
        String actorEmail,
        String action,
        String entityType,
        UUID entityId,
        String beforeData,
        String afterData,
        Instant createdAt
    ) {}
}
