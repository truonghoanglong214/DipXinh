package com.dipxinh.sales.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SaleOrderResponse(
    UUID id,
    UUID shopId,
    String shopSlug,
    String shopName,
    String shopBankAccountInfo,
    String publicCode,
    String trackingToken,
    String channel,
    String status,
    String pickupMethod,
    String deliveryAddress,
    String customerNote,
    CustomerSummary customer,
    BigDecimal subtotalAmount,
    BigDecimal shippingFee,
    BigDecimal totalAmount,
    BigDecimal paidAmount,
    String paymentMethod,
    Instant holdExpiresAt,
    Instant transferReportedAt,
    String transferProofRef,
    Instant codConfirmedAt,
    Instant paidAt,
    Instant completedAt,
    Instant cancelledAt,
    String cancelReason,
    BigDecimal refundedAmount,
    Instant refundedAt,
    String refundMethod,
    Instant createdAt,
    List<LineItemResponse> items
) {
    public record CustomerSummary(
        UUID id,
        String name,
        String phone,
        String email
    ) {}

    public record LineItemResponse(
        UUID id,
        UUID variantId,
        UUID productId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        int quantity,
        int refundedQuantity,
        BigDecimal unitSalePrice,
        BigDecimal lineTotal
    ) {}
}
