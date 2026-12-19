package com.dipxinh.operations.internal.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FittingAppointmentResponse(
    UUID id,
    UUID shopId,
    String shopName,
    Instant startsAt,
    Instant endsAt,
    String status,
    String notes,
    CustomerSummary customer,
    List<FittingItemSummary> items
) {
    public record CustomerSummary(
        UUID id,
        String contactName,
        String contactPhone,
        String contactEmail
    ) {}

    public record FittingItemSummary(
        UUID variantId,
        UUID productId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        boolean hasAvailabilityConflict
    ) {
        public FittingItemSummary(
            UUID variantId,
            UUID productId,
            String productTitle,
            String variantSku,
            String sizeLabel,
            String colorLabel
        ) {
            this(variantId, productId, productTitle, variantSku, sizeLabel, colorLabel, false);
        }
    }
}
