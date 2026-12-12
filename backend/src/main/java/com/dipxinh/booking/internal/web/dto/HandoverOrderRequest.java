package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.util.List;

public record HandoverOrderRequest(
    String paymentMethod,

    @DecimalMin(value = "0.0", message = "Tiền cọc thế chân không được âm")
    BigDecimal depositCollected,

    List<AccessoryCheckItem> accessoriesChecklist
) {}
