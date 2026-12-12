package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CreateWalkInRentalOrderRequest(
    @NotBlank(message = "Tên khách hàng không được để trống")
    @Size(max = 160)
    String customerName,

    @NotBlank(message = "Số điện thoại không được để trống")
    @Size(max = 40)
    String customerPhone,

    @Size(max = 320)
    String customerEmail,

    @NotNull(message = "Thời gian nhận đồ không được để trống")
    Instant pickupAt,

    @NotNull(message = "Thời gian trả đồ không được để trống")
    Instant returnDueAt,

    String pickupMethod,
    String returnMethod,
    String deliveryAddress,

    @DecimalMin(value = "0.0", message = "Phí giao hàng không được âm")
    BigDecimal deliveryFee,

    String alterationNote,
    boolean advancePaidImmediately,
    String paymentMethod,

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
