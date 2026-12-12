package com.dipxinh.catalog.internal.web.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record VariantRequest(
    @NotBlank(message = "Mã biến thể (variantSku) không được để trống")
    @Size(max = 90)
    String variantSku,

    @Size(max = 40)
    String sizeLabel,

    @Size(max = 80)
    String colorLabel,

    String garmentMeasurements,

    @DecimalMin(value = "0.0", message = "Giá thuê cơ bản không được âm")
    BigDecimal rentalBasePrice,

    @Min(value = 1, message = "Số ngày gói cơ bản tối thiểu là 1")
    Integer rentalBaseDays,

    @DecimalMin(value = "0.0", message = "Giá ngày thuê thêm không được âm")
    BigDecimal rentalExtraDayPrice,

    @DecimalMin(value = "0.0", message = "Tiền cọc thế chân không được âm")
    BigDecimal securityDepositAmount,

    @DecimalMin(value = "0.0", message = "Giá bán không được âm")
    BigDecimal salePrice,

    @DecimalMin(value = "0.0", message = "Giá gốc so sánh không được âm")
    BigDecimal compareAtSalePrice
) {}
