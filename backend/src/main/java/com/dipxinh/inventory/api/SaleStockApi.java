package com.dipxinh.inventory.api;

import java.util.UUID;

/**
 * Public sales stock contract exposed by inventory module for sales orders (Storefront 30m hold & POS).
 */
public interface SaleStockApi {

    /**
     * Returns available sale quantity (onHand - reserved) without locking (read-only snapshot for AI tools).
     */
    int getAvailableQuantity(UUID shopId, UUID variantId);

    /**
     * Acquires SELECT FOR UPDATE lock on sale_stock, ensures (onHand - reserved >= quantity),
     * and increments quantity_reserved. Throws 409 Conflict if insufficient.
     */
    void reserveStock(UUID shopId, UUID variantId, int quantity);

    /**
     * Releases reserved quantity when an unpaid hold expires or is cancelled.
     */
    void releaseReservation(UUID shopId, UUID variantId, int quantity);

    /**
     * Deducts sold quantity permanently (releasing reservation if previously reserved)
     * and records an inventory_movements(SALE_OUT) row.
     */
    void commitSaleOut(
        UUID shopId,
        UUID variantId,
        int quantity,
        boolean releaseReserved,
        String orderPublicCode,
        UUID actorUserId
    );

    /**
     * Restocks sold items back into quantity_on_hand when a PAID or COMPLETED sale order is cancelled,
     * and records an inventory_movements(SALE_CANCEL_RESTOCK) row.
     */
    void restockCancelledSale(
        UUID shopId,
        UUID variantId,
        int quantity,
        String orderPublicCode,
        String reason,
        UUID actorUserId
    );
}
