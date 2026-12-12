package com.dipxinh.booking.internal.web.dto;

import java.util.UUID;

public record CustomerSummaryResponse(
    UUID id,
    UUID userId,
    String contactName,
    String contactPhone,
    String contactEmail
) {}
