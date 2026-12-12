package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
public class ShopReportingService {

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
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);

        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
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

        RentalStats rentalStats = queryRentalStats(shopId, rangeStart, rangeEnd);
        SaleStats saleStats = querySaleStats(shopId, rangeStart, rangeEnd);
        BigDecimal heldDeposits = queryHeldDeposits(shopId);

        long pendingRentals = countLong(
            "SELECT COUNT(*) FROM rental_orders WHERE shop_id = ? AND status = 'PENDING_PAYMENT'",
            shopId
        );
        long pendingSales = countLong(
            "SELECT COUNT(*) FROM sale_orders WHERE shop_id = ? AND status = 'PENDING_PAYMENT'",
            shopId
        );

        List<ShopReportSummaryResponse.TodayRentalTask> todayPickups = queryTodayPickups(shopId, todayStart, todayEnd);
        List<ShopReportSummaryResponse.TodayRentalTask> todayReturns = queryTodayReturns(shopId, todayStart, todayEnd);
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
                COALESCE(SUM(r.rental_paid), 0) AS rental_paid_sum,
                COALESCE(SUM(r.late_fee), 0) AS late_fee_sum,
                COALESCE(SUM(r.damage_fee), 0) AS damage_fee_sum,
                COALESCE(SUM(
                    (SELECT COALESCE(SUM(pt.amount), 0)
                     FROM payment_transactions pt
                     WHERE pt.shop_id = r.shop_id
                       AND pt.order_id = r.id
                       AND pt.kind = 'REFUND'
                       AND pt.status = 'VERIFIED'
                       AND pt.idempotency_key LIKE '%:ADVANCE_REFUND')
                ), 0) AS refunded_advance_sum,
                COUNT(CASE WHEN r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED') THEN 1 END) AS active_count
            FROM rental_orders r
            WHERE r.shop_id = ?
              AND COALESCE(r.settled_at, r.handed_over_at, r.confirmed_at, r.created_at) >= ?
              AND COALESCE(r.settled_at, r.handed_over_at, r.confirmed_at, r.created_at) < ?
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal lateFee = scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal refundedAdv = scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal netRentalCollected = rentalPaid.subtract(refundedAdv).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
                BigDecimal netRentalRevenue = netRentalCollected.add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new RentalStats(
                    netRentalRevenue,
                    netRentalCollected,
                    lateFee,
                    damageFee,
                    rs.getLong("active_count")
                );
            },
            shopId,
            start,
            end
        );
    }

    private SaleStats querySaleStats(UUID shopId, Timestamp start, Timestamp end) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                COALESCE(SUM(paid_amount), 0) AS revenue_sum,
                COUNT(*) AS order_count
            FROM sale_orders
            WHERE shop_id = ?
              AND status IN ('PAID', 'COMPLETED')
              AND paid_at >= ?
              AND paid_at < ?
            """,
            (rs, rowNum) -> new SaleStats(
                scale2(rs.getBigDecimal("revenue_sum")),
                rs.getLong("order_count")
            ),
            shopId,
            start,
            end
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

    private long countLong(String sql, UUID shopId) {
        Long val = jdbcTemplate.queryForObject(sql, Long.class, shopId);
        return val != null ? val : 0L;
    }

    private List<ShopReportSummaryResponse.TodayRentalTask> queryTodayPickups(UUID shopId, Timestamp start, Timestamp end) {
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
              AND r.status IN ('CONFIRMED', 'PENDING_PAYMENT')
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
            start,
            end
        );
    }

    private List<ShopReportSummaryResponse.TodayRentalTask> queryTodayReturns(UUID shopId, Timestamp start, Timestamp end) {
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
              AND r.return_due_at >= ?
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
            start,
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
