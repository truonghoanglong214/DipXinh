package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record HandoverOrderRequest(
    String paymentMethod,

    @DecimalMin(value = "0.0", message = "Tiền cọc thế chân không được âm")
    BigDecimal depositCollected,

    List<AccessoryCheckItem> accessoriesChecklist,

    List<ItemUnitSelection> unitAssignments
) {
    public record ItemUnitSelection(
        UUID orderItemId,
        UUID variantId,
        List<UUID> rentalUnitIds
    ) {}
}
