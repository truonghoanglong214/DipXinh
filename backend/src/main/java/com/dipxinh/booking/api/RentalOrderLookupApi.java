package com.dipxinh.booking.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Public sanitized read-only rental order lookup contract for AI Concierge tools.
 * Requires matching shopId + orderCode + normalized customer phone.
 */
public interface RentalOrderLookupApi {

    record SanitizedRentalOrderLookup(
        String orderCode,
        String status,
        String holdStage,
        Instant pickupAt,
        Instant returnDueAt,
        BigDecimal rentalAmount,
        BigDecimal advancePaid,
        BigDecimal depositRequired,
        BigDecimal depositCollected,
        BigDecimal depositRefunded,
        int itemCount
    ) {}

    Optional<SanitizedRentalOrderLookup> lookupByCodeAndPhone(UUID shopId, String orderCode, String phone);
}
