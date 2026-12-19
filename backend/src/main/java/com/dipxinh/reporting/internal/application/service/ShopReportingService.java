package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import com.dipxinh.reporting.internal.web.dto.TodayDeskResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ShopReportingService {

    private static final int MAX_RANGE_DAYS = 366;

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public ShopReportingService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        JdbcTemplate jdbcTemplate,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ShopReportSummaryResponse getSummary(
        UUID shopId,
        UUID actorUserId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);

        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.withDayOfMonth(1);

        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Ngày bắt đầu không được sau ngày kết thúc");
        }

        Timestamp rangeStart = Timestamp.from(effectiveFrom.atStartOfDay(zoneId).toInstant());
        Timestamp rangeEnd = Timestamp.from(effectiveTo.plusDays(1).atStartOfDay(zoneId).toInstant());
        Timestamp todayStart = Timestamp.from(today.atStartOfDay(zoneId).toInstant());
        Timestamp todayEnd = Timestamp.from(today.plusDays(1).atStartOfDay(zoneId).toInstant());
        Timestamp nowTs = Timestamp.from(now);

        RentalStats rentalStats = queryRentalStats(shopId, rangeStart, rangeEnd);
        SaleStats saleStats = querySaleStats(shopId, rangeStart, rangeEnd);
        BigDecimal heldDeposits = queryHeldDeposits(shopId);

        long pendingRentals = countPendingRentals(shopId, nowTs);
        long pendingSales = countPendingSales(shopId, nowTs);

        List<ShopReportSummaryResponse.TodayRentalTask> todayPickups = queryTodayPickups(shopId, todayStart, todayEnd, nowTs);
        List<ShopReportSummaryResponse.TodayRentalTask> todayReturns = queryTodayReturns(shopId, todayEnd);
        List<ShopReportSummaryResponse.TodayFittingTask> todayFittings = queryTodayFittings(shopId, todayStart, todayEnd);

        BigDecimal totalRevenue = rentalStats.rentalRevenue().add(saleStats.saleRevenue()).setScale(2, RoundingMode.HALF_UP);

        return new ShopReportSummaryResponse(
            shopId,
            effectiveFrom.toString(),
            effectiveTo.toString(),
            zoneId.getId(),
            rentalStats.rentalRevenue(),
            rentalStats.rentalCollected(),
            rentalStats.lateFeeRevenue(),
            rentalStats.damageFeeRevenue(),
            rentalStats.ordersCount(),
            saleStats.saleRevenue(),
            saleStats.ordersCount(),
            totalRevenue,
            heldDeposits,
            pendingRentals,
            pendingSales,
            todayPickups,
            todayReturns,
            todayFittings
        );
    }

    @Transactional(readOnly = true)
    public TodayDeskResponse getTodayDesk(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);

        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        Timestamp todayStart = Timestamp.from(today.atStartOfDay(zoneId).toInstant());
        Timestamp todayEnd = Timestamp.from(today.plusDays(1).atStartOfDay(zoneId).toInstant());
        Timestamp nowTs = Timestamp.from(now);

        return new TodayDeskResponse(
            shopId,
            zoneId.getId(),
            countPendingRentals(shopId, nowTs),
            countPendingSales(shopId, nowTs),
            queryTodayPickups(shopId, todayStart, todayEnd, nowTs),
            queryTodayReturns(shopId, todayEnd),
            queryTodayFittings(shopId, todayStart, todayEnd)
        );
    }

    @Transactional(readOnly = true)
    public ShopAnalyticsResponse getAnalytics(
        UUID shopId,
        UUID actorUserId,
        LocalDate fromDate,
        LocalDate toDate,
        String granularityParam
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        return buildAnalytics(shopId, fromDate, toDate, granularityParam);
    }

    @Transactional(readOnly = true)
    public ShopAnalyticsResponse getAnalyticsInternal(UUID shopId, LocalDate fromDate, LocalDate toDate) {
        return buildAnalytics(shopId, fromDate, toDate, "DAY");
    }

    private ShopAnalyticsResponse buildAnalytics(
        UUID shopId,
        LocalDate fromDate,
        LocalDate toDate,
        String granularityParam
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
        String tzId = zoneId.getId();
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

        Timestamp curStart = Timestamp.from(effectiveFrom.atStartOfDay(zoneId).toInstant());
        Timestamp curEnd = Timestamp.from(effectiveTo.plusDays(1).atStartOfDay(zoneId).toInstant());
        Timestamp prevStart = Timestamp.from(prevFrom.atStartOfDay(zoneId).toInstant());
        Timestamp prevEnd = Timestamp.from(prevTo.plusDays(1).atStartOfDay(zoneId).toInstant());
        Timestamp nowTs = Timestamp.from(now);
        Timestamp next7DaysTs = Timestamp.from(now.plus(7, ChronoUnit.DAYS));

        RentalStats curRental = queryRentalStats(shopId, curStart, curEnd);
        RentalStats prevRental = queryRentalStats(shopId, prevStart, prevEnd);
        SaleStats curSale = querySaleStats(shopId, curStart, curEnd);
        SaleStats prevSale = querySaleStats(shopId, prevStart, prevEnd);

        BigDecimal curTotalRev = curRental.rentalRevenue().add(curSale.saleRevenue()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevTotalRev = prevRental.rentalRevenue().add(prevSale.saleRevenue()).setScale(2, RoundingMode.HALF_UP);

        CashflowTotals curCash = queryCashflowTotals(shopId, curStart, curEnd);
        CashflowTotals prevCash = queryCashflowTotals(shopId, prevStart, prevEnd);

        HeldDepositSummary depositSummary = queryHeldDepositSummary(shopId, nowTs, next7DaysTs);
        BigDecimal pendingReceivables = queryPendingReceivables(shopId, nowTs);

        long curOrders = curRental.ordersCount() + curSale.ordersCount();
        long prevOrders = prevRental.ordersCount() + prevSale.ordersCount();
        BigDecimal aov = curOrders > 0
            ? curTotalRev.divide(BigDecimal.valueOf(curOrders), 2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        ShopAnalyticsResponse.KpiSummary kpis = new ShopAnalyticsResponse.KpiSummary(
            curTotalRev,
            computeDeltaPercent(curTotalRev, prevTotalRev),
            curRental.rentalRevenue(),
            computeDeltaPercent(curRental.rentalRevenue(), prevRental.rentalRevenue()),
            curSale.saleRevenue(),
            computeDeltaPercent(curSale.saleRevenue(), prevSale.saleRevenue()),
            curCash.cashIn(),
            curCash.cashOut(),
            curCash.netCashflow(),
            computeDeltaPercent(curCash.netCashflow(), prevCash.netCashflow()),
            depositSummary.heldDeposits(),
            depositSummary.heldOrdersCount(),
            depositSummary.dueNext7Days(),
            pendingReceivables,
            curOrders,
            computeDeltaPercent(curOrders, prevOrders),
            aov
        );

        List<ShopAnalyticsResponse.TimeSeriesPoint> timeSeries = queryShopTimeSeries(
            shopId, effectiveFrom, effectiveTo, curStart, curEnd, granularity, tzId
        );
        List<ShopAnalyticsResponse.PaymentMethodBreakdown> byPaymentMethod = queryPaymentMethodBreakdown(shopId, curStart, curEnd);
        List<ShopAnalyticsResponse.ChannelBreakdown> byChannel = queryChannelBreakdown(shopId, curStart, curEnd);
        ShopAnalyticsResponse.RevenueSourceBreakdown bySource = new ShopAnalyticsResponse.RevenueSourceBreakdown(
            curRental.rentalCollected(),
            curRental.lateFeeRevenue(),
            curRental.damageFeeRevenue(),
            curSale.saleRevenue()
        );
        List<ShopAnalyticsResponse.TopProductItem> topProducts = queryTopProducts(shopId, curStart, curEnd);
        List<ShopAnalyticsResponse.DepositRiskOrderItem> depositRiskOrders = queryDepositRiskOrders(shopId, nowTs);

        return new ShopAnalyticsResponse(
            shopId,
            effectiveFrom.toString(),
            effectiveTo.toString(),
            prevFrom.toString(),
            prevTo.toString(),
            granularity,
            tzId,
            kpis,
            timeSeries,
            byPaymentMethod,
            byChannel,
            bySource,
            topProducts,
            depositRiskOrders
        );
    }

    private record RentalStats(
        BigDecimal rentalRevenue,
        BigDecimal rentalCollected,
        BigDecimal lateFeeRevenue,
        BigDecimal damageFeeRevenue,
        long ordersCount
    ) {}

    private record SaleStats(
        BigDecimal saleRevenue,
        long ordersCount
    ) {}

    private RentalStats queryRentalStats(UUID shopId, Timestamp start, Timestamp end) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.shop_id = ?
                   AND pt.kind = 'COLLECTION'
                   AND pt.status = 'VERIFIED'
                   AND pt.idempotency_key NOT LIKE '%:SECURITY_DEPOSIT'
                   AND pt.idempotency_key NOT LIKE '%:EXTRA_CHARGE'
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS rental_paid_sum,
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.shop_id = ?
                   AND pt.kind = 'REFUND'
                   AND pt.status = 'VERIFIED'
                   AND pt.idempotency_key LIKE '%:ADVANCE_REFUND'
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS refunded_advance_sum,
                (SELECT COALESCE(SUM(r.late_fee), 0)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status = 'COMPLETED'
                   AND r.settled_at >= ?
                   AND r.settled_at < ?) AS late_fee_sum,
                (SELECT COALESCE(SUM(r.damage_fee), 0)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status = 'COMPLETED'
                   AND r.settled_at >= ?
                   AND r.settled_at < ?) AS damage_fee_sum,
                (SELECT COUNT(*)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS active_count
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal lateFee = scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal refundedAdv = scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal netRentalCollected = rentalPaid.subtract(refundedAdv).setScale(2, RoundingMode.HALF_UP);
                BigDecimal netRentalRevenue = netRentalCollected.add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new RentalStats(
                    netRentalRevenue,
                    netRentalCollected,
                    lateFee,
                    damageFee,
                    rs.getLong("active_count")
                );
            },
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end
        );
    }

    private SaleStats querySaleStats(UUID shopId, Timestamp start, Timestamp end) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (
                    (SELECT COALESCE(SUM(paid_amount), 0)
                     FROM sale_orders
                     WHERE shop_id = ?
                       AND paid_at IS NOT NULL
                       AND paid_at >= ?
                       AND paid_at < ?)
                    -
                    (SELECT COALESCE(SUM(refunded_amount), 0)
                     FROM sale_orders
                     WHERE shop_id = ?
                       AND refunded_amount > 0
                       AND refunded_at IS NOT NULL
                       AND refunded_at >= ?
                       AND refunded_at < ?)
                ) AS revenue_sum,
                (SELECT COUNT(*)
                 FROM sale_orders
                 WHERE shop_id = ?
                   AND paid_at IS NOT NULL
                   AND paid_at >= ?
                   AND paid_at < ?) AS order_count
            """,
            (rs, rowNum) -> new SaleStats(
                scale2(rs.getBigDecimal("revenue_sum")),
                rs.getLong("order_count")
            ),
            shopId, start, end,
            shopId, start, end,
            shopId, start, end
        );
    }

    private BigDecimal queryHeldDeposits(UUID shopId) {
        BigDecimal held = jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(
                GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))
            ), 0)
            FROM rental_orders
            WHERE shop_id = ?
              AND status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """,
            BigDecimal.class,
            shopId
        );
        return scale2(held);
    }

    private long countPendingRentals(UUID shopId, Timestamp nowTs) {
        Long val = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM rental_orders
            WHERE shop_id = ?
              AND status = 'PENDING_PAYMENT'
              AND (hold_stage <> 'AWAITING_TRANSFER' OR hold_expires_at IS NULL OR hold_expires_at > ?)
            """,
            Long.class,
            shopId,
            nowTs
        );
        return val != null ? val : 0L;
    }

    private long countPendingSales(UUID shopId, Timestamp nowTs) {
        Long val = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM sale_orders
            WHERE shop_id = ?
              AND status = 'PENDING_PAYMENT'
              AND (transfer_reported_at IS NOT NULL OR hold_expires_at IS NULL OR hold_expires_at > ?)
            """,
            Long.class,
            shopId,
            nowTs
        );
        return val != null ? val : 0L;
    }

    private List<ShopReportSummaryResponse.TodayRentalTask> queryTodayPickups(UUID shopId, Timestamp start, Timestamp end, Timestamp nowTs) {
        return jdbcTemplate.query(
            """
            SELECT
                r.id, r.public_code, r.status,
                c.contact_name, c.contact_phone,
                r.pickup_at, r.return_due_at,
                r.rental_amount, r.deposit_required
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ?
              AND (
                    r.status = 'CONFIRMED'
                    OR (
                        r.status = 'PENDING_PAYMENT'
                        AND (r.hold_stage <> 'AWAITING_TRANSFER' OR r.hold_expires_at IS NULL OR r.hold_expires_at > ?)
                    )
              )
              AND r.pickup_at >= ?
              AND r.pickup_at < ?
            ORDER BY r.pickup_at ASC
            LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayRentalTask(
                rs.getObject("id", UUID.class),
                rs.getString("public_code"),
                rs.getString("status"),
                rs.getString("contact_name"),
                rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("pickup_at")),
                toInstant(rs.getTimestamp("return_due_at")),
                scale2(rs.getBigDecimal("rental_amount")),
                scale2(rs.getBigDecimal("deposit_required"))
            ),
            shopId,
            nowTs,
            start,
            end
        );
    }

    private List<ShopReportSummaryResponse.TodayRentalTask> queryTodayReturns(UUID shopId, Timestamp end) {
        return jdbcTemplate.query(
            """
            SELECT
                r.id, r.public_code, r.status,
                c.contact_name, c.contact_phone,
                r.pickup_at, r.return_due_at,
                r.rental_amount, r.deposit_required
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ?
              AND r.status = 'IN_PROGRESS'
              AND r.return_due_at < ?
            ORDER BY r.return_due_at ASC
            LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayRentalTask(
                rs.getObject("id", UUID.class),
                rs.getString("public_code"),
                rs.getString("status"),
                rs.getString("contact_name"),
                rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("pickup_at")),
                toInstant(rs.getTimestamp("return_due_at")),
                scale2(rs.getBigDecimal("rental_amount")),
                scale2(rs.getBigDecimal("deposit_required"))
            ),
            shopId,
            end
        );
    }

    private List<ShopReportSummaryResponse.TodayFittingTask> queryTodayFittings(UUID shopId, Timestamp start, Timestamp end) {
        return jdbcTemplate.query(
            """
            SELECT
                f.id, f.status,
                c.contact_name, c.contact_phone,
                f.starts_at, f.ends_at, f.notes
            FROM fitting_appointments f
            JOIN customer_profiles c ON c.shop_id = f.shop_id AND c.id = f.customer_id
            WHERE f.shop_id = ?
              AND f.status IN ('PENDING', 'CONFIRMED')
              AND f.starts_at >= ?
              AND f.starts_at < ?
            ORDER BY f.starts_at ASC
            LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayFittingTask(
                rs.getObject("id", UUID.class),
                rs.getString("status"),
                rs.getString("contact_name"),
                rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("starts_at")),
                toInstant(rs.getTimestamp("ends_at")),
                rs.getString("notes")
            ),
            shopId,
            start,
            end
        );
    }

    private record CashflowTotals(BigDecimal cashIn, BigDecimal cashOut) {
        BigDecimal netCashflow() {
            return cashIn.subtract(cashOut).setScale(2, RoundingMode.HALF_UP);
        }
    }

    private record HeldDepositSummary(BigDecimal heldDeposits, long heldOrdersCount, BigDecimal dueNext7Days) {}

    private static final class BucketAcc {
        BigDecimal rentalPaid = BigDecimal.ZERO;
        BigDecimal advRefunded = BigDecimal.ZERO;
        BigDecimal rentalFees = BigDecimal.ZERO;
        BigDecimal saleRevenue = BigDecimal.ZERO;
        BigDecimal cashIn = BigDecimal.ZERO;
        BigDecimal cashOut = BigDecimal.ZERO;
        long ordersCount = 0;
    }

    private CashflowTotals queryCashflowTotals(UUID shopId, Timestamp start, Timestamp end) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (
                    (SELECT COALESCE(SUM(pt.amount), 0)
                     FROM payment_transactions pt
                     WHERE pt.shop_id = ?
                       AND pt.kind = 'COLLECTION'
                       AND pt.status = 'VERIFIED'
                       AND pt.created_at >= ? AND pt.created_at < ?)
                    +
                    (SELECT COALESCE(SUM(so.paid_amount), 0)
                     FROM sale_orders so
                     WHERE so.shop_id = ?
                       AND so.paid_at IS NOT NULL
                       AND so.paid_at >= ? AND so.paid_at < ?)
                ) AS cash_in,
                (
                    (SELECT COALESCE(SUM(pt.amount), 0)
                     FROM payment_transactions pt
                     WHERE pt.shop_id = ?
                       AND pt.kind = 'REFUND'
                       AND pt.status = 'VERIFIED'
                       AND pt.created_at >= ? AND pt.created_at < ?)
                    +
                    (SELECT COALESCE(SUM(so.refunded_amount), 0)
                     FROM sale_orders so
                     WHERE so.shop_id = ?
                       AND so.refunded_amount > 0
                       AND so.refunded_at IS NOT NULL
                       AND so.refunded_at >= ? AND so.refunded_at < ?)
                ) AS cash_out
            """,
            (rs, rowNum) -> new CashflowTotals(
                scale2(rs.getBigDecimal("cash_in")),
                scale2(rs.getBigDecimal("cash_out"))
            ),
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end
        );
    }

    private HeldDepositSummary queryHeldDepositSummary(UUID shopId, Timestamp nowTs, Timestamp next7DaysTs) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                COALESCE(SUM(
                    GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))
                ), 0) AS held_sum,
                COUNT(*) FILTER (
                    WHERE GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee)) > 0
                ) AS held_orders_count,
                COALESCE(SUM(
                    CASE WHEN status = 'IN_PROGRESS' AND return_due_at >= ? AND return_due_at < ?
                         THEN GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))
                         ELSE 0
                    END
                ), 0) AS due_next_7_days
            FROM rental_orders
            WHERE shop_id = ?
              AND status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """,
            (rs, rowNum) -> new HeldDepositSummary(
                scale2(rs.getBigDecimal("held_sum")),
                rs.getLong("held_orders_count"),
                scale2(rs.getBigDecimal("due_next_7_days"))
            ),
            nowTs,
            next7DaysTs,
            shopId
        );
    }

    private BigDecimal queryPendingReceivables(UUID shopId, Timestamp nowTs) {
        BigDecimal total = jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(GREATEST(0, (rental_amount + delivery_fee) - rental_paid)), 0)
                 FROM rental_orders
                 WHERE shop_id = ?
                   AND status = 'CONFIRMED')
                +
                (SELECT COALESCE(SUM(advance_required), 0)
                 FROM rental_orders
                 WHERE shop_id = ?
                   AND status = 'PENDING_PAYMENT'
                   AND (hold_stage = 'AWAITING_VERIFICATION' OR hold_expires_at IS NULL OR hold_expires_at > ?)
                   AND transfer_reported_at IS NOT NULL)
                +
                (SELECT COALESCE(SUM(total_amount), 0)
                 FROM sale_orders
                 WHERE shop_id = ?
                   AND status = 'PENDING_PAYMENT'
                   AND transfer_reported_at IS NOT NULL)
            """,
            BigDecimal.class,
            shopId,
            shopId, nowTs,
            shopId
        );
        return scale2(total);
    }

    private List<ShopAnalyticsResponse.TimeSeriesPoint> queryShopTimeSeries(
        UUID shopId,
        LocalDate from,
        LocalDate to,
        Timestamp start,
        Timestamp end,
        String granularity,
        String tzId
    ) {
        String truncUnit = switch (granularity) {
            case "WEEK" -> "week";
            case "MONTH" -> "month";
            default -> "day";
        };

        Map<LocalDate, BucketAcc> buckets = new LinkedHashMap<>();
        LocalDate cursor = alignBucket(from, granularity);
        LocalDate endBucket = alignBucket(to, granularity);
        while (!cursor.isAfter(endBucket)) {
            buckets.put(cursor, new BucketAcc());
            cursor = stepBucket(cursor, granularity);
        }

        String txSql = String.format(
            """
            SELECT
                date_trunc('%s', pt.created_at AT TIME ZONE ?)::date AS bucket,
                COALESCE(SUM(CASE WHEN pt.kind = 'COLLECTION' THEN pt.amount ELSE 0 END), 0) AS cash_in,
                COALESCE(SUM(CASE WHEN pt.kind = 'REFUND' THEN pt.amount ELSE 0 END), 0) AS cash_out,
                COALESCE(SUM(
                    CASE WHEN pt.kind = 'COLLECTION'
                          AND pt.idempotency_key NOT LIKE '%%:SECURITY_DEPOSIT'
                          AND pt.idempotency_key NOT LIKE '%%:EXTRA_CHARGE'
                         THEN pt.amount ELSE 0 END
                ), 0) AS rental_paid,
                COALESCE(SUM(
                    CASE WHEN pt.kind = 'REFUND'
                          AND pt.idempotency_key LIKE '%%:ADVANCE_REFUND'
                         THEN pt.amount ELSE 0 END
                ), 0) AS adv_refunded
            FROM payment_transactions pt
            WHERE pt.shop_id = ?
              AND pt.status = 'VERIFIED'
              AND pt.created_at >= ?
              AND pt.created_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(txSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.cashIn = acc.cashIn.add(scale2(rs.getBigDecimal("cash_in")));
                acc.cashOut = acc.cashOut.add(scale2(rs.getBigDecimal("cash_out")));
                acc.rentalPaid = acc.rentalPaid.add(scale2(rs.getBigDecimal("rental_paid")));
                acc.advRefunded = acc.advRefunded.add(scale2(rs.getBigDecimal("adv_refunded")));
            }
        }, tzId, shopId, start, end);

        String feesSql = String.format(
            """
            SELECT
                date_trunc('%s', r.settled_at AT TIME ZONE ?)::date AS bucket,
                COALESCE(SUM(r.late_fee + r.damage_fee), 0) AS amt
            FROM rental_orders r
            WHERE r.shop_id = ?
              AND r.status = 'COMPLETED'
              AND r.settled_at >= ?
              AND r.settled_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(feesSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.rentalFees = acc.rentalFees.add(scale2(rs.getBigDecimal("amt")));
            }
        }, tzId, shopId, start, end);

        String rentalOrdersSql = String.format(
            """
            SELECT
                date_trunc('%s', COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) AT TIME ZONE ?)::date AS bucket,
                COUNT(*) AS cnt
            FROM rental_orders r
            WHERE r.shop_id = ?
              AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(rentalOrdersSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.ordersCount += rs.getLong("cnt");
            }
        }, tzId, shopId, start, end);

        String saleSql = String.format(
            """
            SELECT
                date_trunc('%s', so.paid_at AT TIME ZONE ?)::date AS bucket,
                COALESCE(SUM(so.paid_amount), 0) AS amt,
                COUNT(*) AS cnt
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.paid_at IS NOT NULL
              AND so.paid_at >= ?
              AND so.paid_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(saleSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                BigDecimal saleAmt = scale2(rs.getBigDecimal("amt"));
                acc.saleRevenue = acc.saleRevenue.add(saleAmt);
                acc.cashIn = acc.cashIn.add(saleAmt);
                acc.ordersCount += rs.getLong("cnt");
            }
        }, tzId, shopId, start, end);

        String saleRefundSql = String.format(
            """
            SELECT
                date_trunc('%s', so.refunded_at AT TIME ZONE ?)::date AS bucket,
                COALESCE(SUM(so.refunded_amount), 0) AS amt
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.refunded_amount > 0
              AND so.refunded_at IS NOT NULL
              AND so.refunded_at >= ?
              AND so.refunded_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(saleRefundSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                BigDecimal refundAmt = scale2(rs.getBigDecimal("amt"));
                acc.saleRevenue = acc.saleRevenue.subtract(refundAmt);
                acc.cashOut = acc.cashOut.add(refundAmt);
            }
        }, tzId, shopId, start, end);

        List<ShopAnalyticsResponse.TimeSeriesPoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, BucketAcc> entry : buckets.entrySet()) {
            BucketAcc acc = entry.getValue();
            BigDecimal rentalRev = acc.rentalPaid.subtract(acc.advRefunded)
                .add(acc.rentalFees).setScale(2, RoundingMode.HALF_UP);
            result.add(new ShopAnalyticsResponse.TimeSeriesPoint(
                entry.getKey().toString(),
                rentalRev,
                acc.saleRevenue.setScale(2, RoundingMode.HALF_UP),
                acc.cashIn.setScale(2, RoundingMode.HALF_UP),
                acc.cashOut.setScale(2, RoundingMode.HALF_UP),
                acc.ordersCount
            ));
        }
        return result;
    }

    private List<ShopAnalyticsResponse.PaymentMethodBreakdown> queryPaymentMethodBreakdown(
        UUID shopId,
        Timestamp start,
        Timestamp end
    ) {
        Map<String, MethodAcc> map = new LinkedHashMap<>();
        map.put("BANK_TRANSFER", new MethodAcc());
        map.put("CASH", new MethodAcc());

        jdbcTemplate.query(
            """
            SELECT
                pt.method,
                COALESCE(SUM(CASE WHEN pt.kind = 'COLLECTION' THEN pt.amount ELSE 0 END), 0) AS cash_in,
                COALESCE(SUM(CASE WHEN pt.kind = 'REFUND' THEN pt.amount ELSE 0 END), 0) AS cash_out,
                COUNT(*) AS tx_count
            FROM payment_transactions pt
            WHERE pt.shop_id = ?
              AND pt.status = 'VERIFIED'
              AND pt.created_at >= ? AND pt.created_at < ?
            GROUP BY pt.method
            """,
            rs -> {
                String method = rs.getString("method");
                MethodAcc acc = map.computeIfAbsent(method, k -> new MethodAcc());
                acc.cashIn = acc.cashIn.add(scale2(rs.getBigDecimal("cash_in")));
                acc.cashOut = acc.cashOut.add(scale2(rs.getBigDecimal("cash_out")));
                acc.txCount += rs.getLong("tx_count");
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                so.payment_method AS method,
                COALESCE(SUM(so.paid_amount), 0) AS cash_in,
                COUNT(*) AS tx_count
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.paid_at IS NOT NULL
              AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY so.payment_method
            """,
            rs -> {
                String method = rs.getString("method");
                MethodAcc acc = map.computeIfAbsent(method, k -> new MethodAcc());
                acc.cashIn = acc.cashIn.add(scale2(rs.getBigDecimal("cash_in")));
                acc.txCount += rs.getLong("tx_count");
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                COALESCE(
                    so.refund_method,
                    CASE WHEN so.payment_method = 'BANK_TRANSFER' THEN 'BANK_TRANSFER' ELSE 'CASH' END
                ) AS method,
                COALESCE(SUM(so.refunded_amount), 0) AS cash_out,
                COUNT(*) AS tx_count
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.refunded_amount > 0
              AND so.refunded_at IS NOT NULL
              AND so.refunded_at >= ? AND so.refunded_at < ?
            GROUP BY 1
            """,
            rs -> {
                String method = rs.getString("method");
                MethodAcc acc = map.computeIfAbsent(method, k -> new MethodAcc());
                acc.cashOut = acc.cashOut.add(scale2(rs.getBigDecimal("cash_out")));
                acc.txCount += rs.getLong("tx_count");
            },
            shopId, start, end
        );

        List<ShopAnalyticsResponse.PaymentMethodBreakdown> result = new ArrayList<>(map.size());
        for (Map.Entry<String, MethodAcc> entry : map.entrySet()) {
            MethodAcc acc = entry.getValue();
            result.add(new ShopAnalyticsResponse.PaymentMethodBreakdown(
                entry.getKey(),
                acc.cashIn.setScale(2, RoundingMode.HALF_UP),
                acc.cashOut.setScale(2, RoundingMode.HALF_UP),
                acc.cashIn.subtract(acc.cashOut).setScale(2, RoundingMode.HALF_UP),
                acc.txCount
            ));
        }
        return result;
    }

    private List<ShopAnalyticsResponse.ChannelBreakdown> queryChannelBreakdown(
        UUID shopId,
        Timestamp start,
        Timestamp end
    ) {
        Map<String, ChannelAcc> map = new LinkedHashMap<>();
        map.put("STOREFRONT", new ChannelAcc());
        map.put("IN_STORE_POS", new ChannelAcc());

        jdbcTemplate.query(
            """
            SELECT
                r.channel,
                COALESCE(SUM(
                    CASE
                        WHEN pt.kind = 'COLLECTION'
                             AND pt.idempotency_key NOT LIKE '%:SECURITY_DEPOSIT'
                             AND pt.idempotency_key NOT LIKE '%:EXTRA_CHARGE'
                            THEN pt.amount
                        WHEN pt.kind = 'REFUND'
                             AND pt.idempotency_key LIKE '%:ADVANCE_REFUND'
                            THEN -pt.amount
                        ELSE 0
                    END
                ), 0) AS rev
            FROM payment_transactions pt
            JOIN rental_orders r ON r.shop_id = pt.shop_id AND r.id = pt.order_id
            WHERE pt.shop_id = ?
              AND pt.status = 'VERIFIED'
              AND pt.created_at >= ? AND pt.created_at < ?
            GROUP BY r.channel
            """,
            rs -> {
                String ch = rs.getString("channel");
                ChannelAcc acc = map.computeIfAbsent(ch, k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(scale2(rs.getBigDecimal("rev")));
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                r.channel,
                COALESCE(SUM(r.late_fee + r.damage_fee), 0) AS fees
            FROM rental_orders r
            WHERE r.shop_id = ?
              AND r.status = 'COMPLETED'
              AND r.settled_at >= ? AND r.settled_at < ?
            GROUP BY r.channel
            """,
            rs -> {
                String ch = rs.getString("channel");
                ChannelAcc acc = map.computeIfAbsent(ch, k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(scale2(rs.getBigDecimal("fees")));
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                r.channel,
                COUNT(*) AS cnt
            FROM rental_orders r
            WHERE r.shop_id = ?
              AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY r.channel
            """,
            rs -> {
                String ch = rs.getString("channel");
                ChannelAcc acc = map.computeIfAbsent(ch, k -> new ChannelAcc());
                acc.ordersCount += rs.getLong("cnt");
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                so.channel,
                COALESCE(SUM(so.paid_amount), 0) AS rev,
                COUNT(*) AS cnt
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.paid_at IS NOT NULL
              AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY so.channel
            """,
            rs -> {
                String ch = rs.getString("channel");
                ChannelAcc acc = map.computeIfAbsent(ch, k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(scale2(rs.getBigDecimal("rev")));
                acc.ordersCount += rs.getLong("cnt");
            },
            shopId, start, end
        );

        jdbcTemplate.query(
            """
            SELECT
                so.channel,
                COALESCE(SUM(so.refunded_amount), 0) AS refunded
            FROM sale_orders so
            WHERE so.shop_id = ?
              AND so.refunded_amount > 0
              AND so.refunded_at IS NOT NULL
              AND so.refunded_at >= ? AND so.refunded_at < ?
            GROUP BY so.channel
            """,
            rs -> {
                String ch = rs.getString("channel");
                ChannelAcc acc = map.computeIfAbsent(ch, k -> new ChannelAcc());
                acc.revenue = acc.revenue.subtract(scale2(rs.getBigDecimal("refunded")));
            },
            shopId, start, end
        );

        List<ShopAnalyticsResponse.ChannelBreakdown> result = new ArrayList<>(map.size());
        for (Map.Entry<String, ChannelAcc> entry : map.entrySet()) {
            ChannelAcc acc = entry.getValue();
            result.add(new ShopAnalyticsResponse.ChannelBreakdown(
                entry.getKey(),
                acc.revenue.setScale(2, RoundingMode.HALF_UP),
                acc.ordersCount
            ));
        }
        return result;
    }

    private List<ShopAnalyticsResponse.TopProductItem> queryTopProducts(
        UUID shopId,
        Timestamp start,
        Timestamp end
    ) {
        List<ShopAnalyticsResponse.TopProductItem> rentals = jdbcTemplate.query(
            """
            SELECT
                COALESCE(roi.product_id, pv.product_id) AS product_id,
                COALESCE(MAX(roi.product_title), MAX(p.title), 'Sản phẩm thuê') AS product_title,
                COALESCE(SUM(roi.line_rental_total), 0) AS revenue,
                COALESCE(SUM(roi.quantity), 0) AS quantity,
                COUNT(DISTINCT r.id) AS orders_count
            FROM rental_order_items roi
            JOIN rental_orders r ON r.shop_id = roi.shop_id AND r.id = roi.order_id
            LEFT JOIN product_variants pv ON pv.shop_id = roi.shop_id AND pv.id = roi.variant_id
            LEFT JOIN products p ON p.shop_id = pv.shop_id AND p.id = pv.product_id
            WHERE roi.shop_id = ?
              AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY COALESCE(roi.product_id, pv.product_id)
            ORDER BY revenue DESC, quantity DESC
            LIMIT 5
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.TopProductItem(
                rs.getObject("product_id", UUID.class),
                rs.getString("product_title"),
                "RENTAL",
                scale2(rs.getBigDecimal("revenue")),
                rs.getLong("quantity"),
                rs.getLong("orders_count")
            ),
            shopId, start, end
        );

        List<ShopAnalyticsResponse.TopProductItem> sales = jdbcTemplate.query(
            """
            SELECT
                soi.product_id,
                MAX(soi.product_title) AS product_title,
                COALESCE(SUM(soi.line_total), 0) AS revenue,
                COALESCE(SUM(soi.quantity), 0) AS quantity,
                COUNT(DISTINCT so.id) AS orders_count
            FROM sale_order_items soi
            JOIN sale_orders so ON so.shop_id = soi.shop_id AND so.id = soi.order_id
            WHERE soi.shop_id = ?
              AND so.status IN ('PAID', 'COMPLETED')
              AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY soi.product_id
            ORDER BY revenue DESC, quantity DESC
            LIMIT 5
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.TopProductItem(
                rs.getObject("product_id", UUID.class),
                rs.getString("product_title"),
                "SALE",
                scale2(rs.getBigDecimal("revenue")),
                rs.getLong("quantity"),
                rs.getLong("orders_count")
            ),
            shopId, start, end
        );

        List<ShopAnalyticsResponse.TopProductItem> combined = new ArrayList<>(rentals.size() + sales.size());
        combined.addAll(rentals);
        combined.addAll(sales);
        return combined;
    }

    private List<ShopAnalyticsResponse.DepositRiskOrderItem> queryDepositRiskOrders(UUID shopId, Timestamp nowTs) {
        return jdbcTemplate.query(
            """
            SELECT
                r.id,
                r.public_code,
                c.contact_name,
                c.contact_phone,
                r.return_due_at,
                GREATEST(0, r.deposit_collected - r.deposit_refunded - LEAST(r.deposit_collected, r.late_fee + r.damage_fee)) AS deposit_held,
                (r.return_due_at < ?) AS is_overdue
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ?
              AND r.status = 'IN_PROGRESS'
            ORDER BY is_overdue DESC, r.return_due_at ASC
            LIMIT 10
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.DepositRiskOrderItem(
                rs.getObject("id", UUID.class),
                rs.getString("public_code"),
                rs.getString("contact_name"),
                rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("return_due_at")),
                scale2(rs.getBigDecimal("deposit_held")),
                rs.getBoolean("is_overdue")
            ),
            nowTs,
            shopId
        );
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

    private static LocalDate alignBucket(LocalDate date, String granularity) {
        return switch (granularity) {
            case "WEEK" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case "MONTH" -> date.withDayOfMonth(1);
            default -> date;
        };
    }

    private static LocalDate stepBucket(LocalDate bucket, String granularity) {
        return switch (granularity) {
            case "WEEK" -> bucket.plusWeeks(1);
            case "MONTH" -> bucket.plusMonths(1);
            default -> bucket.plusDays(1);
        };
    }

    private static BigDecimal computeDeltaPercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return current.subtract(previous)
            .multiply(BigDecimal.valueOf(100))
            .divide(previous, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal computeDeltaPercent(long current, long previous) {
        if (previous <= 0) {
            return null;
        }
        return BigDecimal.valueOf(current - previous)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(previous), 1, RoundingMode.HALF_UP);
    }

    private static final class MethodAcc {
        BigDecimal cashIn = BigDecimal.ZERO;
        BigDecimal cashOut = BigDecimal.ZERO;
        long txCount = 0;
    }

    private static final class ChannelAcc {
        BigDecimal revenue = BigDecimal.ZERO;
        long ordersCount = 0;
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

    private static BigDecimal scale2(BigDecimal val) {
        return (val != null ? val : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
