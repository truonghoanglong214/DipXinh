package com.dipxinh.inventory.internal.web.dto;

public record AdjustRentalStockRequest(
    int totalDelta,
    int maintenanceDelta,
    String reason
) {}
