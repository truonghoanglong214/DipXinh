package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ReturnAndSettleRequest(
    @DecimalMin(value = "0.0", message = "Phí trả trễ không được âm")
    BigDecimal lateFee,

    @DecimalMin(value = "0.0", message = "Phí đền bù hư hỏng không được âm")
    BigDecimal damageFee,

    String settlementNote,
    String refundMethod,
    String extraChargeMethod,
    List<AccessoryCheckItem> accessoriesChecklist,
    List<UnitOutcomeSelection> unitOutcomes
) {
    public record UnitOutcomeSelection(
        UUID rentalUnitId,
        String returnCondition,
        String notes
    ) {}
}
