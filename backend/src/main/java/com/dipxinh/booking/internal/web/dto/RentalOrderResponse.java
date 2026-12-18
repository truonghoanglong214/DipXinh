package com.dipxinh.booking.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RentalOrderResponse(
    UUID id,
    UUID shopId,
    String shopName,
    String shopSlug,
    String publicCode,
    String trackingToken,
    String status,
    String holdStage,
    String channel,
    Instant holdExpiresAt,
    Instant transferReportedAt,
    String transferProofRef,
    Instant pickupAt,
    Instant returnDueAt,
    Instant blockEndAt,
    String deliveryMethod,
    String returnMethod,
    String deliveryAddress,
    BigDecimal deliveryFee,
    String alterationNote,
    List<AccessoryCheckItem> accessoriesChecklist,
    BigDecimal rentalAmount,
    BigDecimal advanceRequired,
    BigDecimal advancePaid,
    BigDecimal rentalPaid,
    BigDecimal depositRequired,
    BigDecimal depositCollected,
    BigDecimal lateFee,
    BigDecimal suggestedLateFee,
    BigDecimal damageFee,
    BigDecimal depositRefunded,
    BigDecimal extraChargeCollected,
    String settlementNote,
    Instant createdAt,
    Instant confirmedAt,
    Instant handedOverAt,
    Instant returnedAt,
    Instant settledAt,
    Instant cancelledAt,
    String cancelReason,
    Instant bufferReleasedAt,
    String bankAccountInfo,
    CustomerSummaryResponse customer,
    List<OrderItemResponse> items
) {
    public record OrderItemResponse(
        UUID id,
        UUID variantId,
        UUID productId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        int quantity,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal depositPerUnit,
        BigDecimal lineRentalTotal,
        BigDecimal lineDepositTotal,
        List<AssignedUnitDto> assignedUnits
    ) {}

    public record AssignedUnitDto(
        UUID unitId,
        String unitCode,
        String physicalCondition,
        String returnCondition
    ) {}
}
