package com.dipxinh.inventory.api;

import com.dipxinh.catalog.api.CatalogQueryApi;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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

    record ItemUnitAssignmentCommand(
        UUID orderItemId,
        UUID variantId,
        int quantity,
        List<UUID> rentalUnitIds
    ) {}

    record UnitReturnOutcome(
        UUID rentalUnitId,
        String returnCondition,
        String notes
    ) {}

    record AssignedUnitInfo(
        UUID unitId,
        String unitCode,
        String physicalCondition,
        String returnCondition
    ) {}

    /**
     * Returns usable rental quantity without locking (read-only snapshot for AI tools).
     */
    int getUsableQuantity(UUID shopId, UUID variantId);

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

    void assignUnitsForHandover(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        List<ItemUnitAssignmentCommand> items
    );

    boolean releaseUnitsOnReturn(
        UUID shopId,
        UUID orderId,
        Instant readyAt,
        List<UnitReturnOutcome> outcomes
    );

    void releaseOrderUnitsFromCleaning(UUID shopId, UUID orderId);

    Map<UUID, List<AssignedUnitInfo>> findAssignedUnitsByOrder(UUID shopId, UUID orderId);

    Map<UUID, Map<UUID, List<AssignedUnitInfo>>> findAssignedUnitsByOrders(UUID shopId, List<UUID> orderIds);

    List<String> findConflictingConfirmedOrderCodes(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    );
}
