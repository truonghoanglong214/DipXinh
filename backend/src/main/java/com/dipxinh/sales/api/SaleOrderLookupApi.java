package com.dipxinh.sales.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Public sanitized read-only sale order lookup contract for AI Concierge tools.
 * Requires matching shopId + orderCode + normalized customer phone.
 */
public interface SaleOrderLookupApi {

    record SanitizedSaleOrderLookup(
        String orderCode,
        String status,
        String paymentMethod,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal refundedAmount,
        Instant createdAt,
        int itemCount
    ) {}

    Optional<SanitizedSaleOrderLookup> lookupByCodeAndPhone(UUID shopId, String orderCode, String phone);
}
