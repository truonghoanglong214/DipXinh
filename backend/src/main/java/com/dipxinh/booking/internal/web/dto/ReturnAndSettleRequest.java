package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.util.List;

public record ReturnAndSettleRequest(
    @DecimalMin(value = "0.0", message = "Phí trả trễ không được âm")
    BigDecimal lateFee,

    @DecimalMin(value = "0.0", message = "Phí đền bù hư hỏng không được âm")
    BigDecimal damageFee,

    String settlementNote,
    String refundMethod,
    List<AccessoryCheckItem> accessoriesChecklist
) {}
