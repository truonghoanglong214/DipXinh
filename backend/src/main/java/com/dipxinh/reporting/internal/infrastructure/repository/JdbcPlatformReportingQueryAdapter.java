package com.dipxinh.reporting.internal.infrastructure.repository;

import com.dipxinh.reporting.internal.application.port.out.PlatformReportingQueryPort;
import com.dipxinh.reporting.internal.domain.ReportingPeriodUtils;
import com.dipxinh.reporting.internal.web.dto.PlatformOverviewResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformSystemDtos;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Repository
public class JdbcPlatformReportingQueryAdapter implements PlatformReportingQueryPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcPlatformReportingQueryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public PeriodMetrics queryPlatformPeriodMetrics(Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                 WHERE pt.kind = 'COLLECTION' AND pt.status = 'VERIFIED'
                   AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE')
                   AND pt.created_at >= ? AND pt.created_at < ?) AS rental_paid_sum,
                (SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                 WHERE pt.kind = 'REFUND' AND pt.status = 'VERIFIED' AND pt.purpose = 'ADVANCE_REFUND'
                   AND pt.created_at >= ? AND pt.created_at < ?) AS refunded_advance_sum,
                (SELECT COALESCE(SUM(LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due))), 0) FROM rental_orders r
                 WHERE r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?) AS late_fee_sum,
                (SELECT COALESCE(SUM(GREATEST(0, (r.late_fee + r.damage_fee - r.extra_charge_due) - LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)))), 0) FROM rental_orders r
                 WHERE r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?) AS damage_fee_sum,
                (SELECT COUNT(*) FROM rental_orders r
                 WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'SETTLEMENT_PENDING', 'COMPLETED')
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS rental_orders,
                ((SELECT COALESCE(SUM(so.paid_amount), 0) FROM sale_orders so
                  WHERE so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?)
                 - (SELECT COALESCE(SUM(so.refunded_amount), 0) FROM sale_orders so
                    WHERE so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?)) AS sale_gmv,
                (SELECT COUNT(*) FROM sale_orders so
                 WHERE so.paid_at IS NOT NULL AND so.status <> 'CANCELLED' AND so.paid_at >= ? AND so.paid_at < ?) AS sale_orders,
                (SELECT COUNT(*) FROM shops s WHERE s.created_at >= ? AND s.created_at < ?) AS new_shops_count
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal refundedAdv = ReportingPeriodUtils.scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal lateFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal rentalGmv = rentalPaid.subtract(refundedAdv).add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new PeriodMetrics(
                    rentalGmv, ReportingPeriodUtils.scale2(rs.getBigDecimal("sale_gmv")),
                    rs.getLong("rental_orders"), rs.getLong("sale_orders"), rs.getLong("new_shops_count")
                );
            },
            s, e, s, e, s, e, s, e, s, e, s, e, s, e, s, e, s, e
        );
    }

    @Override
    public PeriodMetrics queryShopPeriodMetrics(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                 WHERE pt.shop_id = ? AND pt.kind = 'COLLECTION' AND pt.status = 'VERIFIED'
                   AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE')
                   AND pt.created_at >= ? AND pt.created_at < ?) AS rental_paid_sum,
                (SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                 WHERE pt.shop_id = ? AND pt.kind = 'REFUND' AND pt.status = 'VERIFIED' AND pt.purpose = 'ADVANCE_REFUND'
                   AND pt.created_at >= ? AND pt.created_at < ?) AS refunded_advance_sum,
                (SELECT COALESCE(SUM(LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due))), 0) FROM rental_orders r
                 WHERE r.shop_id = ? AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?) AS late_fee_sum,
                (SELECT COALESCE(SUM(GREATEST(0, (r.late_fee + r.damage_fee - r.extra_charge_due) - LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)))), 0) FROM rental_orders r
                 WHERE r.shop_id = ? AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?) AS damage_fee_sum,
                (SELECT COUNT(*) FROM rental_orders r
                 WHERE r.shop_id = ? AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'SETTLEMENT_PENDING', 'COMPLETED')
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS rental_orders,
                ((SELECT COALESCE(SUM(so.paid_amount), 0) FROM sale_orders so
                  WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?)
                 - (SELECT COALESCE(SUM(so.refunded_amount), 0) FROM sale_orders so
                    WHERE so.shop_id = ? AND so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?)) AS sale_gmv,
                (SELECT COUNT(*) FROM sale_orders so
                 WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.status <> 'CANCELLED' AND so.paid_at >= ? AND so.paid_at < ?) AS sale_orders
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal refundedAdv = ReportingPeriodUtils.scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal lateFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal rentalGmv = rentalPaid.subtract(refundedAdv).add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new PeriodMetrics(
                    rentalGmv, ReportingPeriodUtils.scale2(rs.getBigDecimal("sale_gmv")),
                    rs.getLong("rental_orders"), rs.getLong("sale_orders"), 0L
                );
            },
            shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e
        );
    }

    @Override
    public ShopCounts queryShopCounts() {
        return jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) AS total_shops,
                   COUNT(*) FILTER (WHERE s.status = 'ACTIVE') AS active_shops,
                   COUNT(*) FILTER (WHERE s.status = 'SUSPENDED') AS suspended_shops,
                   COUNT(*) FILTER (WHERE latest_sub.sub_status = 'TRIALING' OR p.code = 'TRIAL') AS trial_shops
            FROM shops s
            LEFT JOIN LATERAL (
                SELECT sub.plan_id, sub.status AS sub_status FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id ORDER BY sub.created_at DESC LIMIT 1
            ) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            """,
            (rs, rowNum) -> new ShopCounts(
                rs.getLong("total_shops"), rs.getLong("active_shops"),
                rs.getLong("trial_shops"), rs.getLong("suspended_shops")
            )
        );
    }

    @Override
    public BigDecimal queryTotalHeldDeposits() {
        BigDecimal held = jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))), 0)
            FROM rental_orders WHERE status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """, BigDecimal.class);
        return ReportingPeriodUtils.scale2(held);
    }

    @Override
    public BigDecimal queryShopHeldDeposits(UUID shopId) {
        BigDecimal held = jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))), 0)
            FROM rental_orders WHERE shop_id = ? AND status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """, BigDecimal.class, shopId);
        return ReportingPeriodUtils.scale2(held);
    }

    @Override
    public OutboxCounts queryOutboxCounts() {
        return jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FILTER (WHERE status = 'PENDING') AS pending_count,
                   COUNT(*) FILTER (WHERE status = 'PROCESSING') AS processing_count,
                   COUNT(*) FILTER (WHERE status = 'PUBLISHED') AS published_count,
                   COUNT(*) FILTER (WHERE status = 'FAILED') AS failed_count
            FROM outbox_events
            """,
            (rs, rowNum) -> new OutboxCounts(
                rs.getLong("pending_count"), rs.getLong("processing_count"),
                rs.getLong("published_count"), rs.getLong("failed_count")
            )
        );
    }

    @Override
    public List<PlatformOverviewResponse.TimeSeriesPoint> queryTimeSeries(
        LocalDate from, LocalDate to, Instant start, Instant end, String granularity
    ) {
        String truncUnit = switch (granularity) {
            case "WEEK" -> "week";
            case "MONTH" -> "month";
            default -> "day";
        };
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);

        Map<LocalDate, BucketAcc> buckets = new LinkedHashMap<>();
        LocalDate cursor = ReportingPeriodUtils.alignBucket(from, granularity);
        LocalDate endBucket = ReportingPeriodUtils.alignBucket(to, granularity);
        while (!cursor.isAfter(endBucket)) {
            buckets.put(cursor, new BucketAcc());
            cursor = ReportingPeriodUtils.stepBucket(cursor, granularity);
        }

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', pt.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COALESCE(SUM(pt.amount), 0) AS amt
            FROM payment_transactions pt WHERE pt.kind = 'COLLECTION' AND pt.status = 'VERIFIED'
              AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE')
              AND pt.created_at >= ? AND pt.created_at < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.rentalPaid = acc.rentalPaid.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', pt.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COALESCE(SUM(pt.amount), 0) AS amt
            FROM payment_transactions pt WHERE pt.kind = 'REFUND' AND pt.status = 'VERIFIED'
              AND pt.purpose = 'ADVANCE_REFUND' AND pt.created_at >= ? AND pt.created_at < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.advRefunded = acc.advRefunded.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', COALESCE(r.settled_at, r.returned_at) AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COALESCE(SUM(GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)), 0) AS amt
            FROM rental_orders r WHERE r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.rentalFees = acc.rentalFees.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COUNT(*) AS cnt
            FROM rental_orders r WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.ordersCount += rs.getLong("cnt");
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', so.paid_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COALESCE(SUM(so.paid_amount), 0) AS amt,
                   COUNT(*) FILTER (WHERE so.status <> 'CANCELLED') AS cnt
            FROM sale_orders so WHERE so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) {
                    acc.saleGmv = acc.saleGmv.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
                    acc.ordersCount += rs.getLong("cnt");
                }
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', so.refunded_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COALESCE(SUM(so.refunded_amount), 0) AS amt
            FROM sale_orders so WHERE so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.saleGmv = acc.saleGmv.subtract(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
            }, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', s.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket, COUNT(*) AS cnt
            FROM shops s WHERE s.created_at >= ? AND s.created_at < ? GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.newShopsCount += rs.getLong("cnt");
            }, s, e);

        List<PlatformOverviewResponse.TimeSeriesPoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, BucketAcc> entry : buckets.entrySet()) {
            BucketAcc acc = entry.getValue();
            BigDecimal rentalGmv = acc.rentalPaid.subtract(acc.advRefunded).add(acc.rentalFees).setScale(2, RoundingMode.HALF_UP);
            result.add(new PlatformOverviewResponse.TimeSeriesPoint(
                entry.getKey().toString(), rentalGmv, acc.saleGmv.setScale(2, RoundingMode.HALF_UP),
                acc.ordersCount, acc.newShopsCount
            ));
        }
        return result;
    }

    @Override
    public List<PlatformOverviewResponse.PlanDistributionItem> queryPlanDistribution() {
        return jdbcTemplate.query(
            """
            SELECT COALESCE(p.code, 'TRIAL') AS plan_code, COALESCE(p.name, 'Dùng thử') AS plan_name, COUNT(*) AS shop_count
            FROM shops s
            LEFT JOIN LATERAL (SELECT sub.plan_id FROM shop_subscriptions sub WHERE sub.shop_id = s.id ORDER BY sub.created_at DESC LIMIT 1) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            GROUP BY 1, 2 ORDER BY shop_count DESC, plan_code ASC
            """,
            (rs, rowNum) -> new PlatformOverviewResponse.PlanDistributionItem(
                rs.getString("plan_code"), rs.getString("plan_name"), rs.getLong("shop_count")
            )
        );
    }

    @Override
    public List<PlatformOverviewResponse.TopShopItem> queryTopShops(Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.query(
            """
            WITH rental_paid AS (
                SELECT pt.shop_id, COALESCE(SUM(pt.amount), 0) AS amt FROM payment_transactions pt
                WHERE pt.kind = 'COLLECTION' AND pt.status = 'VERIFIED'
                  AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE')
                  AND pt.created_at >= ? AND pt.created_at < ? GROUP BY pt.shop_id
            ), adv_refund AS (
                SELECT pt.shop_id, COALESCE(SUM(pt.amount), 0) AS amt FROM payment_transactions pt
                WHERE pt.kind = 'REFUND' AND pt.status = 'VERIFIED' AND pt.purpose = 'ADVANCE_REFUND'
                  AND pt.created_at >= ? AND pt.created_at < ? GROUP BY pt.shop_id
            ), rental_fees AS (
                SELECT r.shop_id, COALESCE(SUM(GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)), 0) AS amt FROM rental_orders r
                WHERE r.status IN ('SETTLEMENT_PENDING', 'COMPLETED') AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ? GROUP BY r.shop_id
            ), rental_cnt AS (
                SELECT r.shop_id, COUNT(*) AS cnt FROM rental_orders r
                WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'SETTLEMENT_PENDING', 'COMPLETED')
                  AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                  AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ? GROUP BY r.shop_id
            ), sale_agg AS (
                SELECT so.shop_id, COALESCE(SUM(so.paid_amount), 0) AS amt,
                       COUNT(*) FILTER (WHERE so.status <> 'CANCELLED') AS cnt FROM sale_orders so
                WHERE so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ? GROUP BY so.shop_id
            ), sale_refund_agg AS (
                SELECT so.shop_id, COALESCE(SUM(so.refunded_amount), 0) AS amt FROM sale_orders so
                WHERE so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ? GROUP BY so.shop_id
            )
            SELECT s.id AS shop_id, s.slug, s.name, s.status, COALESCE(p.code, 'TRIAL') AS plan_code,
                   ((COALESCE(rp.amt, 0) - COALESCE(ar.amt, 0)) + COALESCE(rf.amt, 0) + COALESCE(sa.amt, 0) - COALESCE(sra.amt, 0)) AS gmv,
                   (COALESCE(rc.cnt, 0) + COALESCE(sa.cnt, 0)) AS orders_count
            FROM shops s
            LEFT JOIN LATERAL (SELECT sub.plan_id FROM shop_subscriptions sub WHERE sub.shop_id = s.id ORDER BY sub.created_at DESC LIMIT 1) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            LEFT JOIN rental_paid rp ON rp.shop_id = s.id
            LEFT JOIN adv_refund ar ON ar.shop_id = s.id
            LEFT JOIN rental_fees rf ON rf.shop_id = s.id
            LEFT JOIN rental_cnt rc ON rc.shop_id = s.id
            LEFT JOIN sale_agg sa ON sa.shop_id = s.id
            LEFT JOIN sale_refund_agg sra ON sra.shop_id = s.id
            ORDER BY gmv DESC, orders_count DESC, s.created_at ASC LIMIT 8
            """,
            (rs, rowNum) -> new PlatformOverviewResponse.TopShopItem(
                rs.getObject("shop_id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getString("status"), rs.getString("plan_code"),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("gmv")), rs.getLong("orders_count")
            ), s, e, s, e, s, e, s, e, s, e, s, e
        );
    }

    @Override
    public List<PlatformOverviewResponse.QuotaAlertItem> queryQuotaAlerts() {
        List<PlatformOverviewResponse.QuotaAlertItem> all = jdbcTemplate.query(
            """
            SELECT s.id AS shop_id, s.slug, s.name, COALESCE(p.code, 'TRIAL') AS plan_code,
                   COALESCE(p.product_limit, 0) AS product_limit, COALESCE(p.staff_limit, 0) AS staff_limit,
                   (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.id) AS product_used,
                   (SELECT COUNT(*) FROM shop_memberships m WHERE m.shop_id = s.id AND m.status = 'ACTIVE') AS staff_used
            FROM shops s
            LEFT JOIN LATERAL (SELECT sub.plan_id FROM shop_subscriptions sub WHERE sub.shop_id = s.id ORDER BY sub.created_at DESC LIMIT 1) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            """,
            (rs, rowNum) -> {
                long productUsed = rs.getLong("product_used");
                int productLimit = rs.getInt("product_limit");
                long staffUsed = rs.getLong("staff_used");
                int staffLimit = rs.getInt("staff_limit");
                int productPct = productLimit > 0 ? (int) Math.round(productUsed * 100.0 / productLimit) : 0;
                int staffPct = staffLimit > 0 ? (int) Math.round(staffUsed * 100.0 / staffLimit) : 0;
                return new PlatformOverviewResponse.QuotaAlertItem(
                    rs.getObject("shop_id", UUID.class), rs.getString("slug"), rs.getString("name"),
                    rs.getString("plan_code"), productUsed, productLimit, productPct, staffUsed, staffLimit, staffPct
                );
            }
        );
        return all.stream()
            .filter(item -> item.productUsagePercent() >= 80 || item.staffUsagePercent() >= 80)
            .sorted(Comparator.comparingInt((PlatformOverviewResponse.QuotaAlertItem item) ->
                Math.max(item.productUsagePercent(), item.staffUsagePercent())).reversed())
            .toList();
    }

    @Override
    public Optional<ShopMeta> findShopMeta(UUID shopId) {
        return jdbcTemplate.query(
            """
            SELECT s.id, s.slug, s.name, s.status, s.created_at, u.email AS owner_email, u.display_name AS owner_display_name,
                   COALESCE(p.code, 'TRIAL') AS plan_code, COALESCE(p.product_limit, 0) AS product_limit, COALESCE(p.staff_limit, 0) AS staff_limit,
                   (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.id) AS product_used,
                   (SELECT COUNT(*) FROM shop_memberships m WHERE m.shop_id = s.id AND m.status = 'ACTIVE') AS staff_used,
                   (SELECT COUNT(*) FROM customer_profiles cp WHERE cp.shop_id = s.id) AS active_customers_count
            FROM shops s
            LEFT JOIN app_users u ON u.id = s.owner_user_id
            LEFT JOIN LATERAL (SELECT sub.plan_id FROM shop_subscriptions sub WHERE sub.shop_id = s.id ORDER BY sub.created_at DESC LIMIT 1) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            WHERE s.id = ?
            """,
            (rs, rowNum) -> new ShopMeta(
                rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getString("status"), rs.getString("plan_code"),
                rs.getString("owner_email") == null ? "" : rs.getString("owner_email"),
                rs.getString("owner_display_name") == null ? "" : rs.getString("owner_display_name"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getLong("product_used"), rs.getInt("product_limit"),
                rs.getLong("staff_used"), rs.getInt("staff_limit"),
                rs.getLong("active_customers_count")
            ), shopId
        ).stream().findFirst();
    }

    @Override
    public List<PlatformSystemDtos.OutboxEventItem> findOutboxEvents(String normalizedStatus, int limit) {
        String sql = "SELECT id, shop_id, event_type, status, attempts, created_at, next_attempt_at, published_at FROM outbox_events "
            + ("ALL".equals(normalizedStatus) ? "" : "WHERE status = ? ") + "ORDER BY created_at DESC LIMIT ?";
        return "ALL".equals(normalizedStatus)
            ? jdbcTemplate.query(sql, (rs, rowNum) -> mapOutboxItem(rs), limit)
            : jdbcTemplate.query(sql, (rs, rowNum) -> mapOutboxItem(rs), normalizedStatus, limit);
    }

    @Override
    public Optional<String> findOutboxStatus(UUID eventId) {
        return jdbcTemplate.query("SELECT status FROM outbox_events WHERE id = ?", (rs, rowNum) -> rs.getString("status"), eventId)
            .stream().findFirst();
    }

    @Override
    public void resetFailedOutboxEvent(UUID eventId) {
        jdbcTemplate.update(
            "UPDATE outbox_events SET status = 'PENDING', attempts = 0, next_attempt_at = now() WHERE id = ? AND status = 'FAILED'",
            eventId
        );
    }

    @Override
    public void insertTestEmailOutboxAndAudit(UUID eventId, UUID actorUserId, String payloadJson, String auditAfterJson) {
        jdbcTemplate.update(
            """
            INSERT INTO outbox_events (id, shop_id, event_type, aggregate_id, payload, status, attempts, created_at, next_attempt_at)
            VALUES (?, NULL, 'PLATFORM_TEST_EMAIL', ?, CAST(? AS jsonb), 'PENDING', 0, now(), now())
            """, eventId, eventId, payloadJson
        );
        jdbcTemplate.update(
            """
            INSERT INTO audit_logs (shop_id, actor_user_id, action, aggregate_type, aggregate_id, after_data, occurred_at)
            VALUES (NULL, ?, 'PLATFORM_TEST_EMAIL', 'OUTBOX_EVENT', ?, CAST(? AS jsonb), now())
            """, actorUserId, eventId, auditAfterJson
        );
    }

    @Override
    public List<PlatformSystemDtos.AuditLogItem> findAuditLogs(int limit) {
        return jdbcTemplate.query(
            """
            SELECT a.id, a.shop_id, s.name AS shop_name, a.actor_user_id, u.email AS actor_email,
                   a.action, a.aggregate_type, a.aggregate_id,
                   a.before_data::text AS before_data, a.after_data::text AS after_data, a.occurred_at
            FROM audit_logs a
            LEFT JOIN shops s ON s.id = a.shop_id
            LEFT JOIN app_users u ON u.id = a.actor_user_id
            ORDER BY a.occurred_at DESC LIMIT ?
            """,
            (rs, rowNum) -> new PlatformSystemDtos.AuditLogItem(
                rs.getObject("id", UUID.class), rs.getObject("shop_id", UUID.class), rs.getString("shop_name"),
                rs.getObject("actor_user_id", UUID.class), rs.getString("actor_email"), rs.getString("action"),
                rs.getString("aggregate_type"), rs.getObject("aggregate_id", UUID.class),
                rs.getString("before_data"), rs.getString("after_data"), rs.getTimestamp("occurred_at").toInstant()
            ), limit
        );
    }

    private PlatformSystemDtos.OutboxEventItem mapOutboxItem(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp nextAttempt = rs.getTimestamp("next_attempt_at");
        Timestamp published = rs.getTimestamp("published_at");
        return new PlatformSystemDtos.OutboxEventItem(
            rs.getObject("id", UUID.class), rs.getObject("shop_id", UUID.class),
            rs.getString("event_type"), rs.getString("status"), rs.getInt("attempts"),
            rs.getTimestamp("created_at").toInstant(),
            nextAttempt != null ? nextAttempt.toInstant() : null,
            published != null ? published.toInstant() : null
        );
    }

    private static final class BucketAcc {
        BigDecimal rentalPaid = BigDecimal.ZERO;
        BigDecimal advRefunded = BigDecimal.ZERO;
        BigDecimal rentalFees = BigDecimal.ZERO;
        BigDecimal saleGmv = BigDecimal.ZERO;
        long ordersCount = 0;
        long newShopsCount = 0;
    }
}
