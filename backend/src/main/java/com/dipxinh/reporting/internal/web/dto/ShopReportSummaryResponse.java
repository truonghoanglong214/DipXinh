package com.dipxinh.reporting.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ShopReportSummaryResponse(
    UUID shopId,
    String fromDate,
    String toDate,
    String timeZone,
    BigDecimal rentalRevenue,
    BigDecimal rentalCollected,
    BigDecimal lateFeeRevenue,
    BigDecimal damageFeeRevenue,
    long rentalOrdersCount,
    BigDecimal saleRevenue,
    long saleOrdersCount,
    BigDecimal totalRevenue,
    BigDecimal heldDeposits,
    long pendingRentalOrders,
    long pendingSaleOrders,
    List<TodayRentalTask> todayPickups,
    List<TodayRentalTask> todayReturns,
    List<TodayFittingTask> todayFittings
) {
    public record TodayRentalTask(
        UUID orderId,
        String publicCode,
        String status,
        String customerName,
        String customerPhone,
        Instant pickupAt,
        Instant returnDueAt,
        BigDecimal rentalAmount,
        BigDecimal depositRequired
    ) {}

    public record TodayFittingTask(
        UUID appointmentId,
        String status,
        String customerName,
        String customerPhone,
        Instant startsAt,
        Instant endsAt,
        String notes
    ) {}
}
