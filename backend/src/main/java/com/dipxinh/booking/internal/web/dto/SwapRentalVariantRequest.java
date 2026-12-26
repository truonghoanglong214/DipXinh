package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SwapRentalVariantRequest(
    @NotNull(message = "Vui lòng chọn dòng sản phẩm cần đổi")
    UUID orderItemId,
    @NotNull(message = "Vui lòng chọn size/màu mới")
    UUID newVariantId,
    String reason
) {}
