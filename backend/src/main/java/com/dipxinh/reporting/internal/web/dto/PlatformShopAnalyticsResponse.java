package com.dipxinh.reporting.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PlatformShopAnalyticsResponse(
    UUID shopId,
    String slug,
    String name,
    String status,
    String planCode,
    String ownerEmail,
    String ownerDisplayName,
    Instant createdAt,
    long productUsed,
    int productLimit,
    long staffUsed,
    int staffLimit,
    BigDecimal rentalGmv,
    BigDecimal saleGmv,
    BigDecimal totalGmv,
    long rentalOrdersCount,
    long saleOrdersCount,
    BigDecimal heldDeposits,
    long activeCustomersCount
) {}
