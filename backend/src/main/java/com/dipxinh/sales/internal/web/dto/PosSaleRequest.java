package com.dipxinh.sales.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record PosSaleRequest(
    @NotBlank(message = "Vui lòng nhập tên khách hàng")
    String customerName,

    @NotBlank(message = "Vui lòng nhập số điện thoại khách hàng")
    String customerPhone,

    String customerEmail,
    String pickupMethod,
    String deliveryAddress,
    String customerNote,
    String paymentMethod,
    Boolean markCompleted,

    @NotEmpty(message = "Vui lòng chọn ít nhất 1 sản phẩm bán")
    @Valid
    List<LineItem> items
) {
    public record LineItem(
        @NotNull(message = "Thiếu mã biến thể sản phẩm")
        UUID variantId,

        @Min(value = 1, message = "Số lượng tối thiểu là 1")
        int quantity
    ) {}
}
