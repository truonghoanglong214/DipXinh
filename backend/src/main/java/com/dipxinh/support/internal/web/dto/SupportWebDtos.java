package com.dipxinh.support.internal.web.dto;

import com.dipxinh.support.internal.domain.*;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SupportWebDtos {
    private SupportWebDtos() {}

    public record CreateTicketRequest(
        TicketCategory category,
        TicketPriority priority,
        @NotBlank String subject,
        @NotBlank String description,
        String pageUrl,
        List<String> attachments
    ) {}

    public record AddShopTicketMessageRequest(
        @NotBlank String body,
        List<String> attachments
    ) {}

    public record AddPlatformTicketMessageRequest(
        @NotBlank String body,
        List<String> attachments,
        boolean isInternalNote
    ) {}

    public record UpdateTicketStatusRequest(
        TicketStatus status,
        TicketPriority priority
    ) {}

    public record SupportTicketMessageResponse(
        UUID id,
        UUID ticketId,
        UUID senderUserId,
        String senderRole,
        String body,
        List<String> attachments,
        boolean isInternalNote,
        Instant createdAt
    ) {
        public static SupportTicketMessageResponse fromDomain(SupportTicketMessage m) {
            return new SupportTicketMessageResponse(
                m.id(), m.ticketId(), m.senderUserId(), m.senderRole(),
                m.body(), m.attachments(), m.internalNote(), m.createdAt()
            );
        }
    }

    public record SupportTicketSummaryResponse(
        UUID id,
        String ticketCode,
        UUID shopId,
        String shopName,
        String shopSlug,
        TicketCategory category,
        TicketPriority priority,
        TicketStatus status,
        String subject,
        AiTriageStatus aiTriageStatus,
        AiTriageResult aiTriageResult,
        Instant createdAt,
        Instant updatedAt
    ) {
        public static SupportTicketSummaryResponse from(SupportTicket t, String shopName, String shopSlug) {
            return new SupportTicketSummaryResponse(
                t.id(), t.ticketCode(), t.shopId(), shopName, shopSlug,
                t.category(), t.priority(), t.status(), t.subject(),
                t.aiTriageStatus(), t.aiTriageResult(), t.createdAt(), t.updatedAt()
            );
        }
    }

    public record SupportTicketDetailResponse(
        UUID id,
        String ticketCode,
        UUID shopId,
        String shopName,
        String shopSlug,
        TicketCategory category,
        TicketPriority priority,
        TicketStatus status,
        String subject,
        String description,
        String pageUrl,
        List<String> attachments,
        AiTriageStatus aiTriageStatus,
        int aiTriageAttempts,
        AiTriageResult aiTriageResult,
        Instant resolvedAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt,
        List<SupportTicketMessageResponse> messages
    ) {
        public static SupportTicketDetailResponse from(
            SupportTicket t,
            String shopName,
            String shopSlug,
            List<SupportTicketMessage> messages
        ) {
            return new SupportTicketDetailResponse(
                t.id(), t.ticketCode(), t.shopId(), shopName, shopSlug,
                t.category(), t.priority(), t.status(), t.subject(), t.description(),
                t.pageUrl(), t.attachments(), t.aiTriageStatus(), t.aiTriageAttempts(),
                t.aiTriageResult(), t.resolvedAt(), t.closedAt(), t.createdAt(), t.updatedAt(),
                messages.stream().map(SupportTicketMessageResponse::fromDomain).toList()
            );
        }
    }
}
