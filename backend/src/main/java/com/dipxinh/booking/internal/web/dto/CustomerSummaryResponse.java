package com.dipxinh.booking.internal.web.dto;

import java.util.UUID;

public record CustomerSummaryResponse(
    UUID id,
    UUID userId,
    String contactName,
    String contactPhone,
    String contactEmail,
    String measurements,
    String crmNotes,
    String riskFlag
) {
    public CustomerSummaryResponse(
        UUID id,
        UUID userId,
        String contactName,
        String contactPhone,
        String contactEmail
    ) {
        this(id, userId, contactName, contactPhone, contactEmail, "{}", null, "NONE");
    }
}
