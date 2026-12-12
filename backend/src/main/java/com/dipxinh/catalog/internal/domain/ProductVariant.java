package com.dipxinh.catalog.internal.domain;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductVariant(
    UUID id,
    UUID shopId,
    UUID productId,
    String variantSku,
    String sizeLabel,
    String colorLabel,
    String garmentMeasurements,
    BigDecimal rentalBasePrice,
    int rentalBaseDays,
    BigDecimal rentalExtraDayPrice,
    BigDecimal securityDepositAmount,
    BigDecimal salePrice,
    BigDecimal compareAtSalePrice
) {
}
