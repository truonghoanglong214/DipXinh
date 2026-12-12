package com.dipxinh.inventory.internal.domain;

import java.util.UUID;

public record RentalStock(
    UUID shopId,
    UUID variantId,
    int quantityTotal,
    int quantityMaintenance,
    long version
) {
    public int usableQuantity() {
        return Math.max(0, quantityTotal - quantityMaintenance);
    }
}
