package com.dipxinh.inventory.internal.web.dto;

import java.util.UUID;

public record SaleStockResponse(
    UUID shopId,
    UUID variantId,
    int quantityOnHand,
    int quantityReserved,
    int availableQuantity
) {}
