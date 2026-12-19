package com.dipxinh.support.internal.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SupportTicket(
    UUID id,
    String ticketCode,
    UUID shopId,
    UUID createdByUserId,
    TicketCategory category,
    TicketPriority priority,
    TicketStatus status,
    String subject,
    String description,
    String pageUrl,
    List<String> attachments,
    AiTriageStatus aiTriageStatus,
    int aiTriageAttempts,
    Instant aiTriageNextAttemptAt,
    AiTriageResult aiTriageResult,
    UUID assignedAdminUserId,
    Instant resolvedAt,
    Instant closedAt,
    Instant createdAt,
    Instant updatedAt
) {}
