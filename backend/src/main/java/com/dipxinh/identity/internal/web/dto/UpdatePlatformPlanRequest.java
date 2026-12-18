package com.dipxinh.identity.internal.web.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record UpdatePlatformPlanRequest(
    @NotBlank(message = "Tên gói không được để trống")
    @Size(max = 100, message = "Tên gói tối đa 100 ký tự")
    String name,

    @Min(value = 0, message = "Giới hạn nhân sự phải >= 0")
    int staffLimit,

    @Min(value = 0, message = "Giới hạn sản phẩm phải >= 0")
    int productLimit,

    @NotNull(message = "Giá tháng không được để trống")
    @DecimalMin(value = "0.00", message = "Giá tháng phải >= 0")
    BigDecimal pricePerMonth,

    boolean isActive
) {}
