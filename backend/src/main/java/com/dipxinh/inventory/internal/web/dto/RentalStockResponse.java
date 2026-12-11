package com.dipxinh.inventory.internal.web.dto;

import java.util.UUID;

public record RentalStockResponse(
    UUID shopId,
    UUID variantId,
    int quantityTotal,
    int quantityMaintenance,
    int usableQuantity
) {}
