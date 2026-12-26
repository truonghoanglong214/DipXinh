package com.dipxinh.sales.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record PartialSaleRefundRequest(
    @NotEmpty(message = "Vui lòng chọn ít nhất một sản phẩm cần hoàn trả")
    List<@Valid RefundLine> items,
    Boolean refundShipping,
    String refundMethod,
    String reason,
    Boolean overrideReturnWindow
) {
    public record RefundLine(
        @NotNull(message = "Thiếu orderItemId")
        UUID orderItemId,
        @Min(value = 1, message = "Số lượng hoàn trả phải lớn hơn 0")
        int quantity,
        Boolean restock
    ) {}
}
