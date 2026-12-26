package com.dipxinh.reporting.internal.infrastructure.repository;

import com.dipxinh.reporting.internal.application.port.out.ShopReportingQueryPort;
import com.dipxinh.reporting.internal.domain.ReportingPeriodUtils;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class JdbcShopReportingQueryAdapter implements ShopReportingQueryPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcShopReportingQueryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public RentalStats queryRentalStats(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.shop_id = ?
                   AND pt.kind = 'COLLECTION'
                   AND pt.status = 'VERIFIED'
                   AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE')
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS rental_paid_sum,
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.shop_id = ?
                   AND pt.kind = 'REFUND'
                   AND pt.status = 'VERIFIED'
                   AND pt.purpose = 'ADVANCE_REFUND'
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS refunded_advance_sum,
                (SELECT COALESCE(SUM(
                    CASE WHEN r.late_fee + r.damage_fee > 0
                         THEN LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due))
                         ELSE 0 END
                 ), 0)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED')
                   AND COALESCE(r.settled_at, r.returned_at) >= ?
                   AND COALESCE(r.settled_at, r.returned_at) < ?) AS late_fee_sum,
                (SELECT COALESCE(SUM(
                    GREATEST(0, (r.late_fee + r.damage_fee - r.extra_charge_due)
                        - LEAST(r.late_fee, GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)))
                 ), 0)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED')
                   AND COALESCE(r.settled_at, r.returned_at) >= ?
                   AND COALESCE(r.settled_at, r.returned_at) < ?) AS damage_fee_sum,
                (SELECT COUNT(*)
                 FROM rental_orders r
                 WHERE r.shop_id = ?
                   AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'SETTLEMENT_PENDING', 'COMPLETED')
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS active_count
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal lateFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = ReportingPeriodUtils.scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal refundedAdv = ReportingPeriodUtils.scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal netRentalCollected = rentalPaid.subtract(refundedAdv).setScale(2, RoundingMode.HALF_UP);
                BigDecimal netRentalRevenue = netRentalCollected.add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new RentalStats(netRentalRevenue, netRentalCollected, lateFee, damageFee, rs.getLong("active_count"));
            },
            shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e
        );
    }

    @Override
    public SaleStats querySaleStats(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (
                    (SELECT COALESCE(SUM(paid_amount), 0)
                     FROM sale_orders
                     WHERE shop_id = ? AND paid_at IS NOT NULL AND paid_at >= ? AND paid_at < ?)
                    -
                    (SELECT COALESCE(SUM(refunded_amount), 0)
                     FROM sale_orders
                     WHERE shop_id = ? AND refunded_amount > 0 AND refunded_at IS NOT NULL AND refunded_at >= ? AND refunded_at < ?)
                ) AS revenue_sum,
                (SELECT COUNT(*)
                 FROM sale_orders
                 WHERE shop_id = ? AND paid_at IS NOT NULL AND status <> 'CANCELLED' AND paid_at >= ? AND paid_at < ?) AS order_count
            """,
            (rs, rowNum) -> new SaleStats(ReportingPeriodUtils.scale2(rs.getBigDecimal("revenue_sum")), rs.getLong("order_count")),
            shopId, s, e, shopId, s, e, shopId, s, e
        );
    }

    @Override
    public BigDecimal queryHeldDeposits(UUID shopId) {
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
        return ReportingPeriodUtils.scale2(held);
    }

    @Override
    public long countPendingRentals(UUID shopId, Instant now) {
        Timestamp nowTs = Timestamp.from(now);
        Long val = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM rental_orders
            WHERE shop_id = ?
              AND status = 'PENDING_PAYMENT'
              AND (
                (hold_stage = 'AWAITING_TRANSFER' AND (hold_expires_at IS NULL OR hold_expires_at > ?))
                OR (hold_stage = 'AWAITING_VERIFICATION' AND (verification_expires_at IS NULL OR verification_expires_at > ?))
              )
            """,
            Long.class,
            shopId, nowTs, nowTs
        );
        return val != null ? val : 0L;
    }

    @Override
    public long countPendingSales(UUID shopId, Instant now) {
        Long val = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM sale_orders
            WHERE shop_id = ?
              AND status = 'PENDING_PAYMENT'
              AND (hold_expires_at IS NULL OR hold_expires_at > ?)
            """,
            Long.class,
            shopId, Timestamp.from(now)
        );
        return val != null ? val : 0L;
    }

    @Override
    public List<ShopReportSummaryResponse.TodayRentalTask> queryTodayPickups(UUID shopId, Instant start, Instant end, Instant now) {
        Timestamp nowTs = Timestamp.from(now);
        return jdbcTemplate.query(
            """
            SELECT r.id, r.public_code, r.status, c.contact_name, c.contact_phone,
                   r.pickup_at, r.return_due_at, r.rental_amount, r.deposit_required
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ?
              AND (r.status = 'CONFIRMED' OR (r.status = 'PENDING_PAYMENT'
                   AND (
                     (r.hold_stage = 'AWAITING_TRANSFER' AND (r.hold_expires_at IS NULL OR r.hold_expires_at > ?))
                     OR (r.hold_stage = 'AWAITING_VERIFICATION' AND (r.verification_expires_at IS NULL OR r.verification_expires_at > ?))
                   )))
              AND r.pickup_at >= ? AND r.pickup_at < ?
            ORDER BY r.pickup_at ASC LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayRentalTask(
                rs.getObject("id", UUID.class), rs.getString("public_code"), rs.getString("status"),
                rs.getString("contact_name"), rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("pickup_at")), toInstant(rs.getTimestamp("return_due_at")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_amount")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("deposit_required"))
            ),
            shopId, nowTs, nowTs, Timestamp.from(start), Timestamp.from(end)
        );
    }

    @Override
    public List<ShopReportSummaryResponse.TodayRentalTask> queryTodayReturns(UUID shopId, Instant end) {
        return jdbcTemplate.query(
            """
            SELECT r.id, r.public_code, r.status, c.contact_name, c.contact_phone,
                   r.pickup_at, r.return_due_at, r.rental_amount, r.deposit_required
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ? AND r.status = 'IN_PROGRESS' AND r.return_due_at < ?
            ORDER BY r.return_due_at ASC LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayRentalTask(
                rs.getObject("id", UUID.class), rs.getString("public_code"), rs.getString("status"),
                rs.getString("contact_name"), rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("pickup_at")), toInstant(rs.getTimestamp("return_due_at")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_amount")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("deposit_required"))
            ),
            shopId, Timestamp.from(end)
        );
    }

    @Override
    public List<ShopReportSummaryResponse.TodayFittingTask> queryTodayFittings(UUID shopId, Instant start, Instant end) {
        return jdbcTemplate.query(
            """
            SELECT f.id, f.status, c.contact_name, c.contact_phone, f.starts_at, f.ends_at, f.notes
            FROM fitting_appointments f
            JOIN customer_profiles c ON c.shop_id = f.shop_id AND c.id = f.customer_id
            WHERE f.shop_id = ? AND f.status IN ('PENDING', 'CONFIRMED')
              AND f.starts_at >= ? AND f.starts_at < ?
            ORDER BY f.starts_at ASC LIMIT 30
            """,
            (rs, rowNum) -> new ShopReportSummaryResponse.TodayFittingTask(
                rs.getObject("id", UUID.class), rs.getString("status"),
                rs.getString("contact_name"), rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("starts_at")), toInstant(rs.getTimestamp("ends_at")),
                rs.getString("notes")
            ),
            shopId, Timestamp.from(start), Timestamp.from(end)
        );
    }

    @Override
    public CashflowTotals queryCashflowTotals(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        return jdbcTemplate.queryForObject(
            """
            SELECT
                ((SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                  WHERE pt.shop_id = ? AND pt.kind = 'COLLECTION' AND pt.status = 'VERIFIED' AND pt.created_at >= ? AND pt.created_at < ?)
                 + (SELECT COALESCE(SUM(so.paid_amount), 0) FROM sale_orders so
                    WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?)) AS cash_in,
                ((SELECT COALESCE(SUM(pt.amount), 0) FROM payment_transactions pt
                  WHERE pt.shop_id = ? AND pt.kind = 'REFUND' AND pt.status = 'VERIFIED' AND pt.created_at >= ? AND pt.created_at < ?)
                 + (SELECT COALESCE(SUM(so.refunded_amount), 0) FROM sale_orders so
                    WHERE so.shop_id = ? AND so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?)) AS cash_out
            """,
            (rs, rowNum) -> new CashflowTotals(
                ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_in")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_out"))
            ),
            shopId, s, e, shopId, s, e, shopId, s, e, shopId, s, e
        );
    }

    @Override
    public HeldDepositSummary queryHeldDepositSummary(UUID shopId, Instant now, Instant next7Days) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                COALESCE(SUM(GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))), 0) AS held_sum,
                COUNT(*) FILTER (WHERE GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee)) > 0) AS held_orders_count,
                COALESCE(SUM(CASE WHEN status = 'IN_PROGRESS' AND return_due_at >= ? AND return_due_at < ?
                     THEN GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee)) ELSE 0 END), 0) AS due_next_7_days
            FROM rental_orders
            WHERE shop_id = ? AND status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """,
            (rs, rowNum) -> new HeldDepositSummary(
                ReportingPeriodUtils.scale2(rs.getBigDecimal("held_sum")),
                rs.getLong("held_orders_count"),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("due_next_7_days"))
            ),
            Timestamp.from(now), Timestamp.from(next7Days), shopId
        );
    }

    @Override
    public BigDecimal queryPendingReceivables(UUID shopId, Instant now) {
        BigDecimal total = jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(GREATEST(0, (rental_amount + delivery_fee) - rental_paid)), 0)
                 FROM rental_orders WHERE shop_id = ? AND status = 'CONFIRMED')
                + (SELECT COALESCE(SUM(extra_charge_due), 0)
                   FROM rental_orders WHERE shop_id = ? AND status = 'SETTLEMENT_PENDING')
                + (SELECT COALESCE(SUM(advance_required), 0) FROM rental_orders
                   WHERE shop_id = ? AND status = 'PENDING_PAYMENT'
                     AND (hold_stage = 'AWAITING_VERIFICATION' OR hold_expires_at IS NULL OR hold_expires_at > ?)
                     AND transfer_reported_at IS NOT NULL)
                + (SELECT COALESCE(SUM(total_amount), 0) FROM sale_orders
                   WHERE shop_id = ? AND status = 'PENDING_PAYMENT' AND transfer_reported_at IS NOT NULL)
            """,
            BigDecimal.class,
            shopId, shopId, shopId, Timestamp.from(now), shopId
        );
        return ReportingPeriodUtils.scale2(total);
    }

    @Override
    public List<ShopAnalyticsResponse.TimeSeriesPoint> queryShopTimeSeries(
        UUID shopId, LocalDate from, LocalDate to, Instant start, Instant end, String granularity, String tzId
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
            SELECT date_trunc('%s', pt.created_at AT TIME ZONE ?)::date AS bucket,
                   COALESCE(SUM(CASE WHEN pt.kind = 'COLLECTION' THEN pt.amount ELSE 0 END), 0) AS cash_in,
                   COALESCE(SUM(CASE WHEN pt.kind = 'REFUND' THEN pt.amount ELSE 0 END), 0) AS cash_out,
                   COALESCE(SUM(CASE WHEN pt.kind = 'COLLECTION' AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE') THEN pt.amount ELSE 0 END), 0) AS rental_paid,
                   COALESCE(SUM(CASE WHEN pt.kind = 'REFUND' AND pt.purpose = 'ADVANCE_REFUND' THEN pt.amount ELSE 0 END), 0) AS adv_refunded
            FROM payment_transactions pt
            WHERE pt.shop_id = ? AND pt.status = 'VERIFIED' AND pt.created_at >= ? AND pt.created_at < ?
            GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) {
                    acc.cashIn = acc.cashIn.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_in")));
                    acc.cashOut = acc.cashOut.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_out")));
                    acc.rentalPaid = acc.rentalPaid.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("rental_paid")));
                    acc.advRefunded = acc.advRefunded.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("adv_refunded")));
                }
            }, tzId, shopId, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', COALESCE(r.settled_at, r.returned_at) AT TIME ZONE ?)::date AS bucket,
                   COALESCE(SUM(GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)), 0) AS amt
            FROM rental_orders r
            WHERE r.shop_id = ? AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED')
              AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?
            GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.rentalFees = acc.rentalFees.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("amt")));
            }, tzId, shopId, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) AT TIME ZONE ?)::date AS bucket,
                   COUNT(*) AS cnt
            FROM rental_orders r
            WHERE r.shop_id = ? AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) acc.ordersCount += rs.getLong("cnt");
            }, tzId, shopId, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', so.paid_at AT TIME ZONE ?)::date AS bucket,
                   COALESCE(SUM(so.paid_amount), 0) AS amt,
                   COUNT(*) FILTER (WHERE so.status <> 'CANCELLED') AS cnt
            FROM sale_orders so
            WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) {
                    BigDecimal amt = ReportingPeriodUtils.scale2(rs.getBigDecimal("amt"));
                    acc.saleRevenue = acc.saleRevenue.add(amt);
                    acc.cashIn = acc.cashIn.add(amt);
                    acc.ordersCount += rs.getLong("cnt");
                }
            }, tzId, shopId, s, e);

        jdbcTemplate.query(String.format(
            """
            SELECT date_trunc('%s', so.refunded_at AT TIME ZONE ?)::date AS bucket,
                   COALESCE(SUM(so.refunded_amount), 0) AS amt
            FROM sale_orders so
            WHERE so.shop_id = ? AND so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?
            GROUP BY 1
            """, truncUnit),
            rs -> {
                BucketAcc acc = buckets.get(rs.getDate("bucket").toLocalDate());
                if (acc != null) {
                    BigDecimal amt = ReportingPeriodUtils.scale2(rs.getBigDecimal("amt"));
                    acc.saleRevenue = acc.saleRevenue.subtract(amt);
                    acc.cashOut = acc.cashOut.add(amt);
                }
            }, tzId, shopId, s, e);

        List<ShopAnalyticsResponse.TimeSeriesPoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, BucketAcc> entry : buckets.entrySet()) {
            BucketAcc acc = entry.getValue();
            BigDecimal rentalRev = acc.rentalPaid.subtract(acc.advRefunded).add(acc.rentalFees).setScale(2, RoundingMode.HALF_UP);
            result.add(new ShopAnalyticsResponse.TimeSeriesPoint(
                entry.getKey().toString(), rentalRev,
                acc.saleRevenue.setScale(2, RoundingMode.HALF_UP),
                acc.cashIn.setScale(2, RoundingMode.HALF_UP),
                acc.cashOut.setScale(2, RoundingMode.HALF_UP), acc.ordersCount
            ));
        }
        return result;
    }

    @Override
    public List<ShopAnalyticsResponse.PaymentMethodBreakdown> queryPaymentMethodBreakdown(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        Map<String, MethodAcc> map = new LinkedHashMap<>();
        map.put("BANK_TRANSFER", new MethodAcc());
        map.put("CASH", new MethodAcc());

        jdbcTemplate.query(
            """
            SELECT pt.method,
                   COALESCE(SUM(CASE WHEN pt.kind = 'COLLECTION' THEN pt.amount ELSE 0 END), 0) AS cash_in,
                   COALESCE(SUM(CASE WHEN pt.kind = 'REFUND' THEN pt.amount ELSE 0 END), 0) AS cash_out,
                   COUNT(*) AS tx_count
            FROM payment_transactions pt
            WHERE pt.shop_id = ? AND pt.status = 'VERIFIED' AND pt.created_at >= ? AND pt.created_at < ?
            GROUP BY pt.method
            """,
            rs -> {
                MethodAcc acc = map.computeIfAbsent(rs.getString("method"), k -> new MethodAcc());
                acc.cashIn = acc.cashIn.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_in")));
                acc.cashOut = acc.cashOut.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_out")));
                acc.txCount += rs.getLong("tx_count");
            }, shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT so.payment_method AS method, COALESCE(SUM(so.paid_amount), 0) AS cash_in, COUNT(*) AS tx_count
            FROM sale_orders so WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY so.payment_method
            """,
            rs -> {
                MethodAcc acc = map.computeIfAbsent(rs.getString("method"), k -> new MethodAcc());
                acc.cashIn = acc.cashIn.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_in")));
                acc.txCount += rs.getLong("tx_count");
            }, shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT COALESCE(so.refund_method, CASE WHEN so.payment_method = 'BANK_TRANSFER' THEN 'BANK_TRANSFER' ELSE 'CASH' END) AS method,
                   COALESCE(SUM(so.refunded_amount), 0) AS cash_out, COUNT(*) AS tx_count
            FROM sale_orders so WHERE so.shop_id = ? AND so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?
            GROUP BY 1
            """,
            rs -> {
                MethodAcc acc = map.computeIfAbsent(rs.getString("method"), k -> new MethodAcc());
                acc.cashOut = acc.cashOut.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("cash_out")));
                acc.txCount += rs.getLong("tx_count");
            }, shopId, s, e);

        return map.entrySet().stream()
            .map(en -> new ShopAnalyticsResponse.PaymentMethodBreakdown(
                en.getKey(),
                en.getValue().cashIn.setScale(2, RoundingMode.HALF_UP),
                en.getValue().cashOut.setScale(2, RoundingMode.HALF_UP),
                en.getValue().cashIn.subtract(en.getValue().cashOut).setScale(2, RoundingMode.HALF_UP),
                en.getValue().txCount
            )).toList();
    }

    @Override
    public List<ShopAnalyticsResponse.ChannelBreakdown> queryChannelBreakdown(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        Map<String, ChannelAcc> map = new LinkedHashMap<>();
        map.put("STOREFRONT", new ChannelAcc());
        map.put("IN_STORE_POS", new ChannelAcc());

        jdbcTemplate.query(
            """
            SELECT r.channel,
                   COALESCE(SUM(CASE
                       WHEN pt.kind = 'COLLECTION' AND pt.purpose IN ('ADVANCE', 'RENTAL_BALANCE') THEN pt.amount
                       WHEN pt.kind = 'REFUND' AND pt.purpose = 'ADVANCE_REFUND' THEN -pt.amount
                       ELSE 0 END), 0) AS rev
            FROM payment_transactions pt
            JOIN rental_orders r ON r.shop_id = pt.shop_id AND r.id = pt.order_id
            WHERE pt.shop_id = ? AND pt.status = 'VERIFIED' AND pt.created_at >= ? AND pt.created_at < ?
            GROUP BY r.channel
            """,
            rs -> {
                ChannelAcc acc = map.computeIfAbsent(rs.getString("channel"), k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("rev")));
            },
            shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT r.channel, COALESCE(SUM(GREATEST(0, r.late_fee + r.damage_fee - r.extra_charge_due)), 0) AS fees
            FROM rental_orders r WHERE r.shop_id = ? AND r.status IN ('SETTLEMENT_PENDING', 'COMPLETED')
              AND COALESCE(r.settled_at, r.returned_at) >= ? AND COALESCE(r.settled_at, r.returned_at) < ?
            GROUP BY r.channel
            """,
            rs -> {
                ChannelAcc acc = map.computeIfAbsent(rs.getString("channel"), k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("fees")));
            }, shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT r.channel, COUNT(*) AS cnt FROM rental_orders r
            WHERE r.shop_id = ? AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY r.channel
            """,
            rs -> {
                map.computeIfAbsent(rs.getString("channel"), k -> new ChannelAcc()).ordersCount += rs.getLong("cnt");
            },
            shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT so.channel, COALESCE(SUM(so.paid_amount), 0) AS rev,
                   COUNT(*) FILTER (WHERE so.status <> 'CANCELLED') AS cnt
            FROM sale_orders so WHERE so.shop_id = ? AND so.paid_at IS NOT NULL AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY so.channel
            """,
            rs -> {
                ChannelAcc acc = map.computeIfAbsent(rs.getString("channel"), k -> new ChannelAcc());
                acc.revenue = acc.revenue.add(ReportingPeriodUtils.scale2(rs.getBigDecimal("rev")));
                acc.ordersCount += rs.getLong("cnt");
            }, shopId, s, e);

        jdbcTemplate.query(
            """
            SELECT so.channel, COALESCE(SUM(so.refunded_amount), 0) AS refunded
            FROM sale_orders so WHERE so.shop_id = ? AND so.refunded_amount > 0 AND so.refunded_at IS NOT NULL AND so.refunded_at >= ? AND so.refunded_at < ?
            GROUP BY so.channel
            """,
            rs -> {
                ChannelAcc acc = map.computeIfAbsent(rs.getString("channel"), k -> new ChannelAcc());
                acc.revenue = acc.revenue.subtract(ReportingPeriodUtils.scale2(rs.getBigDecimal("refunded")));
            }, shopId, s, e);

        return map.entrySet().stream()
            .map(en -> new ShopAnalyticsResponse.ChannelBreakdown(
                en.getKey(), en.getValue().revenue.setScale(2, RoundingMode.HALF_UP), en.getValue().ordersCount
            )).toList();
    }

    @Override
    public List<ShopAnalyticsResponse.TopProductItem> queryTopProducts(UUID shopId, Instant start, Instant end) {
        Timestamp s = Timestamp.from(start);
        Timestamp e = Timestamp.from(end);
        List<ShopAnalyticsResponse.TopProductItem> rentals = jdbcTemplate.query(
            """
            SELECT COALESCE(roi.product_id, pv.product_id) AS product_id,
                   COALESCE(MAX(roi.product_title), MAX(p.title), 'Sản phẩm thuê') AS product_title,
                   COALESCE(SUM(roi.line_rental_total), 0) AS revenue,
                   COALESCE(SUM(roi.quantity), 0) AS quantity, COUNT(DISTINCT r.id) AS orders_count
            FROM rental_order_items roi
            JOIN rental_orders r ON r.shop_id = roi.shop_id AND r.id = roi.order_id
            LEFT JOIN product_variants pv ON pv.shop_id = roi.shop_id AND pv.id = roi.variant_id
            LEFT JOIN products p ON p.shop_id = pv.shop_id AND p.id = pv.product_id
            WHERE roi.shop_id = ? AND r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
              AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
            GROUP BY COALESCE(roi.product_id, pv.product_id) ORDER BY revenue DESC, quantity DESC LIMIT 5
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.TopProductItem(
                rs.getObject("product_id", UUID.class), rs.getString("product_title"), "RENTAL",
                ReportingPeriodUtils.scale2(rs.getBigDecimal("revenue")), rs.getLong("quantity"), rs.getLong("orders_count")
            ), shopId, s, e);

        List<ShopAnalyticsResponse.TopProductItem> sales = jdbcTemplate.query(
            """
            SELECT soi.product_id, MAX(soi.product_title) AS product_title,
                   COALESCE(SUM(soi.line_total), 0) AS revenue,
                   COALESCE(SUM(soi.quantity), 0) AS quantity, COUNT(DISTINCT so.id) AS orders_count
            FROM sale_order_items soi
            JOIN sale_orders so ON so.shop_id = soi.shop_id AND so.id = soi.order_id
            WHERE soi.shop_id = ? AND so.status IN ('PAID', 'COMPLETED') AND so.paid_at >= ? AND so.paid_at < ?
            GROUP BY soi.product_id ORDER BY revenue DESC, quantity DESC LIMIT 5
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.TopProductItem(
                rs.getObject("product_id", UUID.class), rs.getString("product_title"), "SALE",
                ReportingPeriodUtils.scale2(rs.getBigDecimal("revenue")), rs.getLong("quantity"), rs.getLong("orders_count")
            ), shopId, s, e);

        List<ShopAnalyticsResponse.TopProductItem> combined = new ArrayList<>(rentals.size() + sales.size());
        combined.addAll(rentals);
        combined.addAll(sales);
        return combined;
    }

    @Override
    public List<ShopAnalyticsResponse.DepositRiskOrderItem> queryDepositRiskOrders(UUID shopId, Instant now) {
        return jdbcTemplate.query(
            """
            SELECT r.id, r.public_code, c.contact_name, c.contact_phone, r.return_due_at,
                   GREATEST(0, r.deposit_collected - r.deposit_refunded - LEAST(r.deposit_collected, r.late_fee + r.damage_fee)) AS deposit_held,
                   (r.return_due_at < ?) AS is_overdue
            FROM rental_orders r
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.shop_id = ? AND r.status = 'IN_PROGRESS'
            ORDER BY is_overdue DESC, r.return_due_at ASC LIMIT 10
            """,
            (rs, rowNum) -> new ShopAnalyticsResponse.DepositRiskOrderItem(
                rs.getObject("id", UUID.class), rs.getString("public_code"),
                rs.getString("contact_name"), rs.getString("contact_phone"),
                toInstant(rs.getTimestamp("return_due_at")),
                ReportingPeriodUtils.scale2(rs.getBigDecimal("deposit_held")), rs.getBoolean("is_overdue")
            ), Timestamp.from(now), shopId
        );
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static final class BucketAcc {
        BigDecimal rentalPaid = BigDecimal.ZERO;
        BigDecimal advRefunded = BigDecimal.ZERO;
        BigDecimal rentalFees = BigDecimal.ZERO;
        BigDecimal saleRevenue = BigDecimal.ZERO;
        BigDecimal cashIn = BigDecimal.ZERO;
        BigDecimal cashOut = BigDecimal.ZERO;
        long ordersCount = 0;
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
}
