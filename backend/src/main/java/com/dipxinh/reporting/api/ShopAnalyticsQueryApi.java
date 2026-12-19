package com.dipxinh.reporting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * PII-free shop analytics query contract exposed by reporting for AI Business Insights.
 */
public interface ShopAnalyticsQueryApi {

    record ChannelMetric(String channel, BigDecimal revenue, long ordersCount) {}
    record MethodMetric(String method, BigDecimal cashIn, BigDecimal cashOut, BigDecimal netAmount, long txCount) {}
    record TopProductMetric(String productTitle, String category, BigDecimal revenue, long quantity, long ordersCount) {}

    record ShopAnalyticsSnapshot(
        String fromDate,
        String toDate,
        BigDecimal totalRevenue,
        BigDecimal totalRevenueDeltaPercent,
        BigDecimal rentalRevenue,
        BigDecimal rentalRevenueDeltaPercent,
        BigDecimal saleRevenue,
        BigDecimal saleRevenueDeltaPercent,
        BigDecimal cashIn,
        BigDecimal cashOut,
        BigDecimal netCashflow,
        BigDecimal heldDeposits,
        long heldDepositOrdersCount,
        BigDecimal depositsDueNext7Days,
        BigDecimal pendingReceivables,
        long totalOrdersCount,
        BigDecimal averageOrderValue,
        BigDecimal lateFeeRevenue,
        BigDecimal damageFeeRevenue,
        int overdueDepositOrdersCount,
        int dueDepositOrdersCount,
        List<ChannelMetric> byChannel,
        List<MethodMetric> byPaymentMethod,
        List<TopProductMetric> topProducts
    ) {}

    ShopAnalyticsSnapshot getShopAnalytics(UUID shopId, LocalDate fromDate, LocalDate toDate);
}
