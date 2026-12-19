package com.dipxinh.support.internal.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InternalAiDtos {
    private InternalAiDtos() {}

    public record ShopContextResult(
        UUID shopId,
        String shopSlug,
        String shopName,
        String timeZone,
        String businessHours,
        int postReturnBufferHours,
        int lateReturnGraceMinutes,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold,
        boolean aiStylistEnabled,
        String aiStylistPersona
    ) {}

    public record CatalogSearchQuery(
        String query,
        String mode,
        BigDecimal maxBudget,
        String size,
        String color,
        Integer limit
    ) {}

    public record CatalogSearchVariantResult(
        UUID variantId,
        String sizeLabel,
        String colorLabel,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal securityDepositAmount,
        BigDecimal salePrice,
        int rentalUsableQuantity,
        int saleAvailableQuantity
    ) {}

    public record CatalogSearchProductResult(
        UUID productId,
        String title,
        String categoryName,
        String description,
        boolean supportsRental,
        boolean supportsSale,
        String includedAccessories,
        String imagesJson,
        List<CatalogSearchVariantResult> variants
    ) {}

    public record AvailabilityCheckCommand(
        List<UUID> variantIds,
        Instant pickupAt,
        Instant returnDueAt
    ) {}

    public record VariantAvailabilityResult(
        UUID variantId,
        UUID productId,
        String productTitle,
        String sizeLabel,
        String colorLabel,
        boolean supportsRental,
        boolean supportsSale,
        int rentalUsableQuantity,
        int rentalBookedQuantity,
        int rentalAvailableQuantity,
        int rentalDays,
        BigDecimal unitRentalAmount,
        BigDecimal unitAdvanceDeposit,
        BigDecimal securityDepositAmount,
        int saleAvailableQuantity,
        BigDecimal salePrice
    ) {}

    public record OrderLookupResult(
        String orderType,
        String orderCode,
        String status,
        String holdStage,
        Instant primaryDate,
        Instant returnDueAt,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal depositRequired,
        BigDecimal depositCollected,
        BigDecimal depositRefunded,
        int itemCount
    ) {}
}
