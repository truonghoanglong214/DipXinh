package com.dipxinh.sales.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record StorefrontSaleCheckoutRequest(
    @NotBlank(message = "Vui lòng nhập họ tên người nhận")
    @Size(max = 160)
    String customerName,

    @NotBlank(message = "Vui lòng nhập số điện thoại liên hệ")
    @Size(max = 40)
    String customerPhone,

    @Email(message = "Email khách hàng không hợp lệ")
    @Size(max = 320)
    String customerEmail,

    String paymentMethod,
    String pickupMethod,
    String deliveryAddress,
    String customerNote,

    @NotEmpty(message = "Giỏ hàng trống, vui lòng chọn ít nhất 1 sản phẩm")
    @Valid
    List<LineItem> items
) {
    public record LineItem(
        @NotNull(message = "Thiếu mã biến thể sản phẩm")
        UUID variantId,

        @Min(value = 1, message = "Số lượng mua tối thiểu là 1")
        int quantity
    ) {}
}
