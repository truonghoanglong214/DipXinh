package com.dipxinh.reporting.internal.application.port.out;

import com.dipxinh.reporting.internal.web.dto.PlatformOverviewResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformSystemDtos;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlatformReportingQueryPort {

    record PeriodMetrics(
        BigDecimal rentalGmv,
        BigDecimal saleGmv,
        long rentalOrders,
        long saleOrders,
        long newShopsCount
    ) {}

    record ShopCounts(long totalShops, long activeShops, long trialShops, long suspendedShops) {}

    record OutboxCounts(long pendingCount, long processingCount, long publishedCount, long failedCount) {}

    record ShopMeta(
        UUID id,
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
        long activeCustomersCount
    ) {}

    PeriodMetrics queryPlatformPeriodMetrics(Instant start, Instant end);

    PeriodMetrics queryShopPeriodMetrics(UUID shopId, Instant start, Instant end);

    ShopCounts queryShopCounts();

    BigDecimal queryTotalHeldDeposits();

    BigDecimal queryShopHeldDeposits(UUID shopId);

    OutboxCounts queryOutboxCounts();

    List<PlatformOverviewResponse.TimeSeriesPoint> queryTimeSeries(
        LocalDate from, LocalDate to, Instant start, Instant end, String granularity
    );

    List<PlatformOverviewResponse.PlanDistributionItem> queryPlanDistribution();

    List<PlatformOverviewResponse.TopShopItem> queryTopShops(Instant start, Instant end);

    List<PlatformOverviewResponse.QuotaAlertItem> queryQuotaAlerts();

    Optional<ShopMeta> findShopMeta(UUID shopId);

    List<PlatformSystemDtos.OutboxEventItem> findOutboxEvents(String normalizedStatus, int limit);

    Optional<String> findOutboxStatus(UUID eventId);

    void resetFailedOutboxEvent(UUID eventId);

    void insertTestEmailOutboxAndAudit(UUID eventId, UUID actorUserId, String payloadJson, String auditAfterJson);

    List<PlatformSystemDtos.AuditLogItem> findAuditLogs(int limit);
}
