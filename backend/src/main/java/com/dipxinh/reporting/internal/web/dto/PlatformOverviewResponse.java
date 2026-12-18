package com.dipxinh.reporting.internal.web.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PlatformOverviewResponse(
    String fromDate,
    String toDate,
    String granularity,
    String timeZone,
    KpiBlock kpis,
    List<TimeSeriesPoint> timeSeries,
    List<PlanDistributionItem> planDistribution,
    List<TopShopItem> topShops,
    List<QuotaAlertItem> quotaAlerts
) {
    public record KpiBlock(
        BigDecimal totalGmv,
        BigDecimal gmvDeltaPercent,
        BigDecimal rentalGmv,
        BigDecimal saleGmv,
        long totalOrders,
        BigDecimal ordersDeltaPercent,
        long rentalOrders,
        long saleOrders,
        long totalShops,
        long activeShops,
        long trialShops,
        long suspendedShops,
        long newShopsInPeriod,
        BigDecimal newShopsDeltaPercent,
        BigDecimal heldDepositsTotal,
        long outboxPendingCount,
        long outboxFailedCount
    ) {}

    public record TimeSeriesPoint(
        String bucket,
        BigDecimal rentalGmv,
        BigDecimal saleGmv,
        long ordersCount,
        long newShopsCount
    ) {}

    public record PlanDistributionItem(
        String planCode,
        String planName,
        long shopCount
    ) {}

    public record TopShopItem(
        UUID shopId,
        String slug,
        String name,
        String status,
        String planCode,
        BigDecimal gmv,
        long ordersCount
    ) {}

    public record QuotaAlertItem(
        UUID shopId,
        String slug,
        String name,
        String planCode,
        long productUsed,
        int productLimit,
        int productUsagePercent,
        long staffUsed,
        int staffLimit,
        int staffUsagePercent
    ) {}
}
