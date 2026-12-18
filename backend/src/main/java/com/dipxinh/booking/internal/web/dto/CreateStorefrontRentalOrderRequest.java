package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CreateStorefrontRentalOrderRequest(
    @NotBlank(message = "Tên khách hàng không được để trống")
    @Size(max = 160)
    String customerName,

    @NotBlank(message = "Số điện thoại không được để trống")
    @Size(max = 40)
    String customerPhone,

    @Email(message = "Email khách hàng không hợp lệ")
    @Size(max = 320)
    String customerEmail,

    @NotNull(message = "Thời gian nhận đồ không được để trống")
    Instant pickupAt,

    @NotNull(message = "Thời gian trả đồ không được để trống")
    Instant returnDueAt,

    String pickupMethod,
    String returnMethod,
    String deliveryAddress,
    String alterationNote,
    Boolean acceptedTerms,

    @NotEmpty(message = "Đơn thuê phải có ít nhất 1 sản phẩm")
    @Valid
    List<OrderItemInput> items
) {
    public record OrderItemInput(
        @NotNull(message = "Mã biến thể không được để trống")
        UUID variantId,

        @Min(value = 1, message = "Số lượng thuê phải lớn hơn 0")
        int quantity
    ) {}
}
