package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.application.port.out.PlatformReportingQueryPort;
import com.dipxinh.reporting.internal.domain.ReportingPeriodUtils;
import com.dipxinh.reporting.internal.web.dto.PlatformOverviewResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformShopAnalyticsResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

@Service
public class PlatformReportingService {

    private static final String PLATFORM_TIME_ZONE = "Asia/Ho_Chi_Minh";
    private static final ZoneId PLATFORM_ZONE_ID = ZoneId.of(PLATFORM_TIME_ZONE);
    private static final int MAX_RANGE_DAYS = 366;

    private final TenantGuard tenantGuard;
    private final PlatformReportingQueryPort queryPort;
    private final Clock clock;

    public PlatformReportingService(
        TenantGuard tenantGuard,
        PlatformReportingQueryPort queryPort,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.queryPort = queryPort;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlatformOverviewResponse getOverview(UUID actorUserId, LocalDate fromDate, LocalDate toDate, String granularityParam) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        DateRange range = resolveDateRange(fromDate, toDate);
        String granularity = normalizeGranularity(granularityParam);

        Instant curStart = range.from().atStartOfDay(PLATFORM_ZONE_ID).toInstant();
        Instant curEnd = range.to().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant();
        Instant prevStart = range.prevFrom().atStartOfDay(PLATFORM_ZONE_ID).toInstant();
        Instant prevEnd = range.prevTo().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant();

        var current = queryPort.queryPlatformPeriodMetrics(curStart, curEnd);
        var previous = queryPort.queryPlatformPeriodMetrics(prevStart, prevEnd);
        var shopCounts = queryPort.queryShopCounts();
        var outboxCounts = queryPort.queryOutboxCounts();

        BigDecimal totalGmv = current.rentalGmv().add(current.saleGmv()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevTotalGmv = previous.rentalGmv().add(previous.saleGmv()).setScale(2, RoundingMode.HALF_UP);
        long totalOrders = current.rentalOrders() + current.saleOrders();
        long prevTotalOrders = previous.rentalOrders() + previous.saleOrders();

        var kpis = new PlatformOverviewResponse.KpiBlock(
            totalGmv, ReportingPeriodUtils.computeDeltaPercent(totalGmv, prevTotalGmv),
            current.rentalGmv(), current.saleGmv(),
            totalOrders, ReportingPeriodUtils.computeDeltaPercent(totalOrders, prevTotalOrders),
            current.rentalOrders(), current.saleOrders(),
            shopCounts.totalShops(), shopCounts.activeShops(), shopCounts.trialShops(), shopCounts.suspendedShops(),
            current.newShopsCount(), ReportingPeriodUtils.computeDeltaPercent(current.newShopsCount(), previous.newShopsCount()),
            queryPort.queryTotalHeldDeposits(), outboxCounts.pendingCount(), outboxCounts.failedCount()
        );

        return new PlatformOverviewResponse(
            range.from().toString(), range.to().toString(), granularity, PLATFORM_TIME_ZONE, kpis,
            queryPort.queryTimeSeries(range.from(), range.to(), curStart, curEnd, granularity),
            queryPort.queryPlanDistribution(),
            queryPort.queryTopShops(curStart, curEnd),
            queryPort.queryQuotaAlerts()
        );
    }

    @Transactional(readOnly = true)
    public PlatformShopAnalyticsResponse getShopAnalytics(UUID actorUserId, UUID shopId, LocalDate fromDate, LocalDate toDate) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        DateRange range = resolveDateRange(fromDate, toDate);
        Instant start = range.from().atStartOfDay(PLATFORM_ZONE_ID).toInstant();
        Instant end = range.to().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant();

        var meta = queryPort.findShopMeta(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        var metrics = queryPort.queryShopPeriodMetrics(shopId, start, end);
        BigDecimal totalGmv = metrics.rentalGmv().add(metrics.saleGmv()).setScale(2, RoundingMode.HALF_UP);

        return new PlatformShopAnalyticsResponse(
            meta.id(), meta.slug(), meta.name(), meta.status(), meta.planCode(),
            meta.ownerEmail(), meta.ownerDisplayName(), meta.createdAt(),
            meta.productUsed(), meta.productLimit(), meta.staffUsed(), meta.staffLimit(),
            metrics.rentalGmv(), metrics.saleGmv(), totalGmv,
            metrics.rentalOrders(), metrics.saleOrders(),
            queryPort.queryShopHeldDeposits(shopId), meta.activeCustomersCount()
        );
    }

    private DateRange resolveDateRange(LocalDate fromDate, LocalDate toDate) {
        LocalDate today = LocalDate.now(clock.withZone(PLATFORM_ZONE_ID));
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.minusDays(29);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Ngày bắt đầu không được sau ngày kết thúc");
        }
        long spanDays = ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1;
        if (spanDays > MAX_RANGE_DAYS) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Khoảng thời gian thống kê tối đa 366 ngày");
        }
        LocalDate prevTo = effectiveFrom.minusDays(1);
        return new DateRange(effectiveFrom, effectiveTo, prevTo.minusDays(spanDays - 1), prevTo);
    }

    private String normalizeGranularity(String granularityParam) {
        if (granularityParam == null || granularityParam.isBlank()) {
            return "DAY";
        }
        String normalized = granularityParam.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("DAY") && !normalized.equals("WEEK") && !normalized.equals("MONTH")) {
            throw new BusinessRuleException("INVALID_GRANULARITY", "Granularity chỉ hỗ trợ DAY, WEEK hoặc MONTH");
        }
        return normalized;
    }

    private record DateRange(LocalDate from, LocalDate to, LocalDate prevFrom, LocalDate prevTo) {}
}
