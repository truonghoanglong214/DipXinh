package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CollectDebtRequest(
    @NotNull(message = "Vui lòng nhập số tiền thu công nợ")
    @DecimalMin(value = "0.01", message = "Số tiền thu phải lớn hơn 0")
    BigDecimal amount,
    String paymentMethod,
    String note
) {}
