package com.dipxinh.inventory.internal.web.dto;

public record AdjustSaleStockRequest(
    int quantityDelta,
    String reason
) {}
