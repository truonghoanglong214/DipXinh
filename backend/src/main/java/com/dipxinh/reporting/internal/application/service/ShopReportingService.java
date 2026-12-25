package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.application.port.out.ShopReportingQueryPort;
import com.dipxinh.reporting.internal.domain.ReportingPeriodUtils;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import com.dipxinh.reporting.internal.web.dto.TodayDeskResponse;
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
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ShopReportingService {

    private static final int MAX_RANGE_DAYS = 366;

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final ShopReportingQueryPort queryPort;
    private final Clock clock;

    public ShopReportingService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        ShopReportingQueryPort queryPort,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.queryPort = queryPort;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ShopReportSummaryResponse getSummary(UUID shopId, UUID actorUserId, LocalDate fromDate, LocalDate toDate) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);

        ZoneId zoneId = resolveZone(shop.timeZone());
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Ngày bắt đầu không được sau ngày kết thúc");
        }

        Instant rangeStart = effectiveFrom.atStartOfDay(zoneId).toInstant();
        Instant rangeEnd = effectiveTo.plusDays(1).atStartOfDay(zoneId).toInstant();
        Instant todayStart = today.atStartOfDay(zoneId).toInstant();
        Instant todayEnd = today.plusDays(1).atStartOfDay(zoneId).toInstant();

        var rentalStats = queryPort.queryRentalStats(shopId, rangeStart, rangeEnd);
        var saleStats = queryPort.querySaleStats(shopId, rangeStart, rangeEnd);
        BigDecimal totalRevenue = rentalStats.rentalRevenue().add(saleStats.saleRevenue()).setScale(2, RoundingMode.HALF_UP);

        return new ShopReportSummaryResponse(
            shopId, effectiveFrom.toString(), effectiveTo.toString(), zoneId.getId(),
            rentalStats.rentalRevenue(), rentalStats.rentalCollected(),
            rentalStats.lateFeeRevenue(), rentalStats.damageFeeRevenue(), rentalStats.ordersCount(),
            saleStats.saleRevenue(), saleStats.ordersCount(), totalRevenue,
            queryPort.queryHeldDeposits(shopId),
            queryPort.countPendingRentals(shopId, now), queryPort.countPendingSales(shopId, now),
            queryPort.queryTodayPickups(shopId, todayStart, todayEnd, now),
            queryPort.queryTodayReturns(shopId, todayEnd),
            queryPort.queryTodayFittings(shopId, todayStart, todayEnd)
        );
    }

    @Transactional(readOnly = true)
    public TodayDeskResponse getTodayDesk(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);

        ZoneId zoneId = resolveZone(shop.timeZone());
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        Instant todayStart = today.atStartOfDay(zoneId).toInstant();
        Instant todayEnd = today.plusDays(1).atStartOfDay(zoneId).toInstant();

        return new TodayDeskResponse(
            shopId, zoneId.getId(),
            queryPort.countPendingRentals(shopId, now), queryPort.countPendingSales(shopId, now),
            queryPort.queryTodayPickups(shopId, todayStart, todayEnd, now),
            queryPort.queryTodayReturns(shopId, todayEnd),
            queryPort.queryTodayFittings(shopId, todayStart, todayEnd)
        );
    }

    @Transactional(readOnly = true)
    public ShopAnalyticsResponse getAnalytics(UUID shopId, UUID actorUserId, LocalDate fromDate, LocalDate toDate, String granularityParam) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        return buildAnalytics(shopId, fromDate, toDate, granularityParam);
    }

    @Transactional(readOnly = true)
    public ShopAnalyticsResponse getAnalyticsInternal(UUID shopId, LocalDate fromDate, LocalDate toDate) {
        return buildAnalytics(shopId, fromDate, toDate, "DAY");
    }

    private ShopAnalyticsResponse buildAnalytics(UUID shopId, LocalDate fromDate, LocalDate toDate, String granularityParam) {
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);
        ZoneId zoneId = resolveZone(shop.timeZone());
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(zoneId));

        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Ngày bắt đầu không được sau ngày kết thúc");
        }
        long spanDays = ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1;
        if (spanDays > MAX_RANGE_DAYS) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Khoảng thời gian thống kê tối đa 366 ngày");
        }

        String granularity = normalizeGranularity(granularityParam);
        LocalDate prevTo = effectiveFrom.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(spanDays - 1);

        Instant curStart = effectiveFrom.atStartOfDay(zoneId).toInstant();
        Instant curEnd = effectiveTo.plusDays(1).atStartOfDay(zoneId).toInstant();
        Instant prevStart = prevFrom.atStartOfDay(zoneId).toInstant();
        Instant prevEnd = prevTo.plusDays(1).atStartOfDay(zoneId).toInstant();

        var curRental = queryPort.queryRentalStats(shopId, curStart, curEnd);
        var prevRental = queryPort.queryRentalStats(shopId, prevStart, prevEnd);
        var curSale = queryPort.querySaleStats(shopId, curStart, curEnd);
        var prevSale = queryPort.querySaleStats(shopId, prevStart, prevEnd);

        BigDecimal curTotalRev = curRental.rentalRevenue().add(curSale.saleRevenue()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevTotalRev = prevRental.rentalRevenue().add(prevSale.saleRevenue()).setScale(2, RoundingMode.HALF_UP);
        var curCash = queryPort.queryCashflowTotals(shopId, curStart, curEnd);
        var prevCash = queryPort.queryCashflowTotals(shopId, prevStart, prevEnd);
        var depositSummary = queryPort.queryHeldDepositSummary(shopId, now, now.plus(7, ChronoUnit.DAYS));

        long curOrders = curRental.ordersCount() + curSale.ordersCount();
        long prevOrders = prevRental.ordersCount() + prevSale.ordersCount();
        BigDecimal aov = curOrders > 0
            ? curTotalRev.divide(BigDecimal.valueOf(curOrders), 2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        var kpis = new ShopAnalyticsResponse.KpiSummary(
            curTotalRev, ReportingPeriodUtils.computeDeltaPercent(curTotalRev, prevTotalRev),
            curRental.rentalRevenue(), ReportingPeriodUtils.computeDeltaPercent(curRental.rentalRevenue(), prevRental.rentalRevenue()),
            curSale.saleRevenue(), ReportingPeriodUtils.computeDeltaPercent(curSale.saleRevenue(), prevSale.saleRevenue()),
            curCash.cashIn(), curCash.cashOut(), curCash.netCashflow(),
            ReportingPeriodUtils.computeDeltaPercent(curCash.netCashflow(), prevCash.netCashflow()),
            depositSummary.heldDeposits(), depositSummary.heldOrdersCount(), depositSummary.dueNext7Days(),
            queryPort.queryPendingReceivables(shopId, now),
            curOrders, ReportingPeriodUtils.computeDeltaPercent(curOrders, prevOrders), aov
        );

        var bySource = new ShopAnalyticsResponse.RevenueSourceBreakdown(
            curRental.rentalCollected(), curRental.lateFeeRevenue(), curRental.damageFeeRevenue(), curSale.saleRevenue()
        );
        List<ShopAnalyticsResponse.TimeSeriesPoint> timeSeries = queryPort.queryShopTimeSeries(
            shopId, effectiveFrom, effectiveTo, curStart, curEnd, granularity, zoneId.getId()
        );

        return new ShopAnalyticsResponse(
            shopId, effectiveFrom.toString(), effectiveTo.toString(), prevFrom.toString(), prevTo.toString(),
            granularity, zoneId.getId(), kpis, timeSeries,
            queryPort.queryPaymentMethodBreakdown(shopId, curStart, curEnd),
            queryPort.queryChannelBreakdown(shopId, curStart, curEnd),
            bySource,
            queryPort.queryTopProducts(shopId, curStart, curEnd),
            queryPort.queryDepositRiskOrders(shopId, now)
        );
    }

    private ShopDirectory.ShopOperationalInfo requireShop(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    private static String normalizeGranularity(String granularityParam) {
        if (granularityParam == null || granularityParam.isBlank()) {
            return "DAY";
        }
        String normalized = granularityParam.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("DAY") && !normalized.equals("WEEK") && !normalized.equals("MONTH")) {
            throw new BusinessRuleException("INVALID_GRANULARITY", "Granularity chỉ hỗ trợ DAY, WEEK hoặc MONTH");
        }
        return normalized;
    }

    private static ZoneId resolveZone(String tz) {
        if (tz == null || tz.isBlank()) {
            return ZoneId.of("Asia/Ho_Chi_Minh");
        }
        try {
            return ZoneId.of(tz.trim());
        } catch (Exception ex) {
            return ZoneId.of("Asia/Ho_Chi_Minh");
        }
    }
}
