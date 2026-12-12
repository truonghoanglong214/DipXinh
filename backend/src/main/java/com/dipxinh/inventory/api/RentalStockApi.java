package com.dipxinh.inventory.api;

import com.dipxinh.catalog.api.CatalogQueryApi;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Public inventory contract exposed by the inventory module for rental booking.
 */
public interface RentalStockApi {

    record RentalPriceBreakdown(
        int rentalDays,
        BigDecimal unitRentalAmount,
        BigDecimal lineRentalTotal,
        BigDecimal unitAdvanceDeposit,
        BigDecimal lineDepositTotal
    ) {}

    /**
     * Acquires a row-level PESSIMISTIC_WRITE lock (SELECT FOR UPDATE) on rental_stock
     * and returns usable quantity = max(0, quantityTotal - quantityMaintenance).
     */
    int lockAndGetUsableQuantity(UUID shopId, UUID variantId);

    /**
     * Computes peak concurrent booked quantity in half-open [windowStart, windowEnd)
     * across active holds, confirmed/in-progress orders, and completed orders still in wash buffer.
     */
    int computePeakBookedQuantity(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    );

    int calculateRentalDays(Instant pickupAt, Instant returnDueAt);

    RentalPriceBreakdown calculateVariantPricing(
        CatalogQueryApi.VariantCatalogInfo variant,
        int rentalDays,
        int quantity
    );
}
