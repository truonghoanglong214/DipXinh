package com.dipxinh.support.internal.application.port.out;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbound port returning PII-free tenant health & diagnostics metrics for AI triage/tools.
 */
public interface ShopDiagnosticsQueryPort {

    record ShopDiagnosticsSnapshot(
        UUID shopId,
        String shopStatus,
        String planCode,
        String planName,
        String subscriptionStatus,
        Instant subscriptionEndsAt,
        int failedOutbox24h,
        int openRentalOrdersCount,
        int openSaleOrdersCount,
        int publishedProductsCount
    ) {}

    ShopDiagnosticsSnapshot fetchDiagnostics(UUID shopId);
}
