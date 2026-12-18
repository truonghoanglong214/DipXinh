package com.dipxinh.reporting.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ShopAnalyticsResponse(
    UUID shopId,
    String fromDate,
    String toDate,
    String previousFromDate,
    String previousToDate,
    String granularity,
    String timeZone,
    KpiSummary kpis,
    List<TimeSeriesPoint> timeSeries,
    List<PaymentMethodBreakdown> byPaymentMethod,
    List<ChannelBreakdown> byChannel,
    RevenueSourceBreakdown bySource,
    List<TopProductItem> topProducts,
    List<DepositRiskOrderItem> depositRiskOrders
) {
    public record KpiSummary(
        BigDecimal totalRevenue,
        BigDecimal totalRevenueDeltaPercent,
        BigDecimal rentalRevenue,
        BigDecimal rentalRevenueDeltaPercent,
        BigDecimal saleRevenue,
        BigDecimal saleRevenueDeltaPercent,
        BigDecimal cashIn,
        BigDecimal cashOut,
        BigDecimal netCashflow,
        BigDecimal netCashflowDeltaPercent,
        BigDecimal heldDeposits,
        long heldDepositOrdersCount,
        BigDecimal depositsDueNext7Days,
        BigDecimal pendingReceivables,
        long totalOrdersCount,
        BigDecimal ordersDeltaPercent,
        BigDecimal averageOrderValue
    ) {}

    public record TimeSeriesPoint(
        String bucket,
        BigDecimal rentalRevenue,
        BigDecimal saleRevenue,
        BigDecimal cashIn,
        BigDecimal cashOut,
        long ordersCount
    ) {}

    public record PaymentMethodBreakdown(
        String method,
        BigDecimal cashIn,
        BigDecimal cashOut,
        BigDecimal netAmount,
        long txCount
    ) {}

    public record ChannelBreakdown(
        String channel,
        BigDecimal revenue,
        long ordersCount
    ) {}

    public record RevenueSourceBreakdown(
        BigDecimal rentalBase,
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal sale
    ) {}

    public record TopProductItem(
        UUID productId,
        String productTitle,
        String category,
        BigDecimal revenue,
        long quantity,
        long ordersCount
    ) {}

    public record DepositRiskOrderItem(
        UUID orderId,
        String publicCode,
        String customerName,
        String customerPhone,
        Instant returnDueAt,
        BigDecimal depositHeld,
        boolean isOverdue
    ) {}
}
