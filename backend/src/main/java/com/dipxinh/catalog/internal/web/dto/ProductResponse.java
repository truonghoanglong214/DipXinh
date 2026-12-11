package com.dipxinh.catalog.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
    UUID id,
    UUID shopId,
    UUID categoryId,
    String sku,
    String title,
    String description,
    boolean supportsRental,
    boolean supportsSale,
    boolean isPublished,
    String includedAccessories,
    String images,
    Instant createdAt,
    List<VariantResponse> variants
) {
    public record VariantResponse(
        UUID id,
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
    ) {}
}
