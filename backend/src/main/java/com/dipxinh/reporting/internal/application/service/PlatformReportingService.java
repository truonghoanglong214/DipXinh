package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.web.dto.PlatformOverviewResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformSystemDtos;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PlatformReportingService {

    private static final String PLATFORM_TIME_ZONE = "Asia/Ho_Chi_Minh";
    private static final ZoneId PLATFORM_ZONE_ID = ZoneId.of(PLATFORM_TIME_ZONE);
    private static final int MAX_RANGE_DAYS = 366;

    private final TenantGuard tenantGuard;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PlatformReportingService(
        TenantGuard tenantGuard,
        JdbcTemplate jdbcTemplate,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlatformOverviewResponse getOverview(
        UUID actorUserId,
        LocalDate fromDate,
        LocalDate toDate,
        String granularityParam
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        DateRange range = resolveDateRange(fromDate, toDate);
        String granularity = normalizeGranularity(granularityParam);

        Timestamp curStart = Timestamp.from(range.from().atStartOfDay(PLATFORM_ZONE_ID).toInstant());
        Timestamp curEnd = Timestamp.from(range.to().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant());
        Timestamp prevStart = Timestamp.from(range.prevFrom().atStartOfDay(PLATFORM_ZONE_ID).toInstant());
        Timestamp prevEnd = Timestamp.from(range.prevTo().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant());

        PeriodMetrics current = queryPlatformPeriodMetrics(curStart, curEnd);
        PeriodMetrics previous = queryPlatformPeriodMetrics(prevStart, prevEnd);
        ShopCounts shopCounts = queryShopCounts();
        BigDecimal heldDepositsTotal = queryTotalHeldDeposits();
        OutboxCounts outboxCounts = queryOutboxCounts();

        BigDecimal totalGmv = current.rentalGmv().add(current.saleGmv()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevTotalGmv = previous.rentalGmv().add(previous.saleGmv()).setScale(2, RoundingMode.HALF_UP);
        long totalOrders = current.rentalOrders() + current.saleOrders();
        long prevTotalOrders = previous.rentalOrders() + previous.saleOrders();

        PlatformOverviewResponse.KpiBlock kpis = new PlatformOverviewResponse.KpiBlock(
            totalGmv,
            computeDeltaPercent(totalGmv, prevTotalGmv),
            current.rentalGmv(),
            current.saleGmv(),
            totalOrders,
            computeDeltaPercent(totalOrders, prevTotalOrders),
            current.rentalOrders(),
            current.saleOrders(),
            shopCounts.totalShops(),
            shopCounts.activeShops(),
            shopCounts.trialShops(),
            shopCounts.suspendedShops(),
            current.newShopsCount(),
            computeDeltaPercent(current.newShopsCount(), previous.newShopsCount()),
            heldDepositsTotal,
            outboxCounts.pendingCount(),
            outboxCounts.failedCount()
        );

        List<PlatformOverviewResponse.TimeSeriesPoint> timeSeries = queryTimeSeries(
            range.from(),
            range.to(),
            curStart,
            curEnd,
            granularity
        );
        List<PlatformOverviewResponse.PlanDistributionItem> planDistribution = queryPlanDistribution();
        List<PlatformOverviewResponse.TopShopItem> topShops = queryTopShops(curStart, curEnd);
        List<PlatformOverviewResponse.QuotaAlertItem> quotaAlerts = queryQuotaAlerts();

        return new PlatformOverviewResponse(
            range.from().toString(),
            range.to().toString(),
            granularity,
            PLATFORM_TIME_ZONE,
            kpis,
            timeSeries,
            planDistribution,
            topShops,
            quotaAlerts
        );
    }

    @Transactional(readOnly = true)
    public PlatformShopAnalyticsResponse getShopAnalytics(
        UUID actorUserId,
        UUID shopId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        DateRange range = resolveDateRange(fromDate, toDate);
        Timestamp start = Timestamp.from(range.from().atStartOfDay(PLATFORM_ZONE_ID).toInstant());
        Timestamp end = Timestamp.from(range.to().plusDays(1).atStartOfDay(PLATFORM_ZONE_ID).toInstant());

        List<ShopMeta> metaRows = jdbcTemplate.query(
            """
            SELECT
                s.id,
                s.slug,
                s.name,
                s.status,
                s.created_at,
                u.email AS owner_email,
                u.display_name AS owner_display_name,
                COALESCE(p.code, 'TRIAL') AS plan_code,
                COALESCE(p.product_limit, 0) AS product_limit,
                COALESCE(p.staff_limit, 0) AS staff_limit,
                (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.id) AS product_used,
                (SELECT COUNT(*) FROM shop_memberships m WHERE m.shop_id = s.id AND m.status = 'ACTIVE') AS staff_used,
                (SELECT COUNT(*) FROM customer_profiles cp WHERE cp.shop_id = s.id) AS active_customers_count
            FROM shops s
            LEFT JOIN app_users u ON u.id = s.owner_user_id
            LEFT JOIN LATERAL (
                SELECT sub.plan_id
                FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id
                ORDER BY sub.created_at DESC
                LIMIT 1
            ) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            WHERE s.id = ?
            """,
            (rs, rowNum) -> new ShopMeta(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("status"),
                rs.getString("plan_code"),
                nullToEmpty(rs.getString("owner_email")),
                nullToEmpty(rs.getString("owner_display_name")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getLong("product_used"),
                rs.getInt("product_limit"),
                rs.getLong("staff_used"),
                rs.getInt("staff_limit"),
                rs.getLong("active_customers_count")
            ),
            shopId
        );

        ShopMeta meta = metaRows.stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        PeriodMetrics metrics = queryShopPeriodMetrics(shopId, start, end);
        BigDecimal heldDeposits = queryShopHeldDeposits(shopId);
        BigDecimal totalGmv = metrics.rentalGmv().add(metrics.saleGmv()).setScale(2, RoundingMode.HALF_UP);

        return new PlatformShopAnalyticsResponse(
            meta.id(),
            meta.slug(),
            meta.name(),
            meta.status(),
            meta.planCode(),
            meta.ownerEmail(),
            meta.ownerDisplayName(),
            meta.createdAt(),
            meta.productUsed(),
            meta.productLimit(),
            meta.staffUsed(),
            meta.staffLimit(),
            metrics.rentalGmv(),
            metrics.saleGmv(),
            totalGmv,
            metrics.rentalOrders(),
            metrics.saleOrders(),
            heldDeposits,
            meta.activeCustomersCount()
        );
    }

    @Transactional(readOnly = true)
    public PlatformSystemDtos.OutboxSummaryResponse getOutboxSummary(
        UUID actorUserId,
        String statusParam,
        int limit
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        int safeLimit = Math.max(1, Math.min(limit, 200));
        String normalizedStatus = statusParam == null ? "ALL" : statusParam.trim().toUpperCase(Locale.ROOT);
        if (!normalizedStatus.equals("ALL")
            && !normalizedStatus.equals("PENDING")
            && !normalizedStatus.equals("PROCESSING")
            && !normalizedStatus.equals("PUBLISHED")
            && !normalizedStatus.equals("FAILED")) {
            throw new BusinessRuleException("INVALID_OUTBOX_STATUS", "Trạng thái outbox không hợp lệ");
        }

        OutboxCounts counts = queryOutboxCounts();

        String sql = """
            SELECT id, shop_id, event_type, status, attempts, created_at, next_attempt_at, published_at
            FROM outbox_events
            """ + (normalizedStatus.equals("ALL") ? "" : "WHERE status = ? ") + """
            ORDER BY created_at DESC
            LIMIT ?
            """;

        List<PlatformSystemDtos.OutboxEventItem> items = normalizedStatus.equals("ALL")
            ? jdbcTemplate.query(sql, (rs, rowNum) -> mapOutboxItem(rs), safeLimit)
            : jdbcTemplate.query(sql, (rs, rowNum) -> mapOutboxItem(rs), normalizedStatus, safeLimit);

        return new PlatformSystemDtos.OutboxSummaryResponse(
            counts.pendingCount(),
            counts.processingCount(),
            counts.publishedCount(),
            counts.failedCount(),
            items
        );
    }

    @Transactional
    public void retryOutboxEvent(UUID eventId, UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        List<String> statuses = jdbcTemplate.query(
            "SELECT status FROM outbox_events WHERE id = ?",
            (rs, rowNum) -> rs.getString("status"),
            eventId
        );

        String currentStatus = statuses.stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("OUTBOX_EVENT_NOT_FOUND", "Không tìm thấy sự kiện outbox"));

        if (!"FAILED".equals(currentStatus)) {
            throw new BusinessRuleException("OUTBOX_NOT_FAILED", "Chỉ có thể thử lại sự kiện ở trạng thái FAILED");
        }

        jdbcTemplate.update(
            "UPDATE outbox_events SET status = 'PENDING', attempts = 0, next_attempt_at = now() WHERE id = ? AND status = 'FAILED'",
            eventId
        );
    }

    @Transactional
    public PlatformSystemDtos.SendTestEmailResponse sendTestEmail(UUID actorUserId, String toEmail) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        String normalizedEmail = toEmail == null ? "" : toEmail.trim();
        if (normalizedEmail.isEmpty()) {
            throw new BusinessRuleException("INVALID_EMAIL", "Địa chỉ email không được để trống");
        }

        UUID eventId = UUID.randomUUID();
        String payloadJson;
        String auditAfterJson;
        try {
            payloadJson = objectMapper.writeValueAsString(Map.of(
                "toEmail", normalizedEmail,
                "subject", "[DịpXinh] Kiểm tra cấu hình SMTP thành công",
                "htmlBody", "<div style=\"font-family:sans-serif;line-height:1.6\"><h3>Kiểm tra SMTP DịpXinh</h3><p>Hệ thống gửi email Outbox &amp; SMTP đang hoạt động bình thường.</p></div>",
                "textBody", "Kiem tra SMTP DipXinh: He thong gui email Outbox & SMTP dang hoat dong binh thuong."
            ));
            auditAfterJson = objectMapper.writeValueAsString(Map.of(
                "toEmail", normalizedEmail,
                "outboxEventId", eventId.toString()
            ));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize test email payload", ex);
        }

        jdbcTemplate.update(
            """
            INSERT INTO outbox_events (
                id, shop_id, event_type, aggregate_id, payload, status, attempts, created_at, next_attempt_at
            )
            VALUES (?, NULL, 'PLATFORM_TEST_EMAIL', ?, CAST(? AS jsonb), 'PENDING', 0, now(), now())
            """,
            eventId,
            eventId,
            payloadJson
        );

        jdbcTemplate.update(
            """
            INSERT INTO audit_logs (
                shop_id, actor_user_id, action, aggregate_type, aggregate_id, after_data, occurred_at
            )
            VALUES (NULL, ?, 'PLATFORM_TEST_EMAIL', 'OUTBOX_EVENT', ?, CAST(? AS jsonb), now())
            """,
            actorUserId,
            eventId,
            auditAfterJson
        );

        return new PlatformSystemDtos.SendTestEmailResponse(eventId, normalizedEmail, "PENDING");
    }

    @Transactional(readOnly = true)
    public List<PlatformSystemDtos.AuditLogItem> getAuditLogs(UUID actorUserId, int limit) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        int safeLimit = Math.max(1, Math.min(limit, 200));
        return jdbcTemplate.query(
            """
            SELECT
                a.id,
                a.shop_id,
                s.name AS shop_name,
                a.actor_user_id,
                u.email AS actor_email,
                a.action,
                a.aggregate_type,
                a.aggregate_id,
                a.before_data::text AS before_data,
                a.after_data::text AS after_data,
                a.occurred_at
            FROM audit_logs a
            LEFT JOIN shops s ON s.id = a.shop_id
            LEFT JOIN app_users u ON u.id = a.actor_user_id
            ORDER BY a.occurred_at DESC
            LIMIT ?
            """,
            (rs, rowNum) -> new PlatformSystemDtos.AuditLogItem(
                rs.getObject("id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_name"),
                rs.getObject("actor_user_id", UUID.class),
                rs.getString("actor_email"),
                rs.getString("action"),
                rs.getString("aggregate_type"),
                rs.getObject("aggregate_id", UUID.class),
                rs.getString("before_data"),
                rs.getString("after_data"),
                rs.getTimestamp("occurred_at").toInstant()
            ),
            safeLimit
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
        LocalDate prevFrom = prevTo.minusDays(spanDays - 1);
        return new DateRange(effectiveFrom, effectiveTo, prevFrom, prevTo);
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

    private PeriodMetrics queryPlatformPeriodMetrics(Timestamp start, Timestamp end) {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.kind = 'COLLECTION'
                   AND pt.status = 'VERIFIED'
                   AND pt.idempotency_key NOT LIKE '%:SECURITY_DEPOSIT'
                   AND pt.idempotency_key NOT LIKE '%:EXTRA_CHARGE'
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS rental_paid_sum,
                (SELECT COALESCE(SUM(pt.amount), 0)
                 FROM payment_transactions pt
                 WHERE pt.kind = 'REFUND'
                   AND pt.status = 'VERIFIED'
                   AND pt.idempotency_key LIKE '%:ADVANCE_REFUND'
                   AND pt.created_at >= ?
                   AND pt.created_at < ?) AS refunded_advance_sum,
                (SELECT COALESCE(SUM(r.late_fee), 0)
                 FROM rental_orders r
                 WHERE r.status = 'COMPLETED'
                   AND r.settled_at >= ?
                   AND r.settled_at < ?) AS late_fee_sum,
                (SELECT COALESCE(SUM(r.damage_fee), 0)
                 FROM rental_orders r
                 WHERE r.status = 'COMPLETED'
                   AND r.settled_at >= ?
                   AND r.settled_at < ?) AS damage_fee_sum,
                (SELECT COUNT(*)
                 FROM rental_orders r
                 WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS rental_orders,
                (
                    (SELECT COALESCE(SUM(so.paid_amount), 0)
                     FROM sale_orders so
                     WHERE so.paid_at IS NOT NULL
                       AND so.paid_at >= ?
                       AND so.paid_at < ?)
                    -
                    (SELECT COALESCE(SUM(so.refunded_amount), 0)
                     FROM sale_orders so
                     WHERE so.refunded_amount > 0
                       AND so.refunded_at IS NOT NULL
                       AND so.refunded_at >= ?
                       AND so.refunded_at < ?)
                ) AS sale_gmv,
                (SELECT COUNT(*)
                 FROM sale_orders so
                 WHERE so.paid_at IS NOT NULL
                   AND so.paid_at >= ?
                   AND so.paid_at < ?) AS sale_orders,
                (SELECT COUNT(*)
                 FROM shops s
                 WHERE s.created_at >= ?
                   AND s.created_at < ?) AS new_shops_count
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal refundedAdv = scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal lateFee = scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal rentalGmv = rentalPaid.subtract(refundedAdv)
                    .add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new PeriodMetrics(
                    rentalGmv,
                    scale2(rs.getBigDecimal("sale_gmv")),
                    rs.getLong("rental_orders"),
                    rs.getLong("sale_orders"),
                    rs.getLong("new_shops_count")
                );
            },
            start, end,
            start, end,
            start, end,
            start, end,
            start, end,
            start, end,
            start, end,
            start, end,
            start, end
        );
    }

    private PeriodMetrics queryShopPeriodMetrics(UUID shopId, Timestamp start, Timestamp end) {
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
                   AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?) AS rental_orders,
                (
                    (SELECT COALESCE(SUM(so.paid_amount), 0)
                     FROM sale_orders so
                     WHERE so.shop_id = ?
                       AND so.paid_at IS NOT NULL
                       AND so.paid_at >= ?
                       AND so.paid_at < ?)
                    -
                    (SELECT COALESCE(SUM(so.refunded_amount), 0)
                     FROM sale_orders so
                     WHERE so.shop_id = ?
                       AND so.refunded_amount > 0
                       AND so.refunded_at IS NOT NULL
                       AND so.refunded_at >= ?
                       AND so.refunded_at < ?)
                ) AS sale_gmv,
                (SELECT COUNT(*)
                 FROM sale_orders so
                 WHERE so.shop_id = ?
                   AND so.paid_at IS NOT NULL
                   AND so.paid_at >= ?
                   AND so.paid_at < ?) AS sale_orders
            """,
            (rs, rowNum) -> {
                BigDecimal rentalPaid = scale2(rs.getBigDecimal("rental_paid_sum"));
                BigDecimal refundedAdv = scale2(rs.getBigDecimal("refunded_advance_sum"));
                BigDecimal lateFee = scale2(rs.getBigDecimal("late_fee_sum"));
                BigDecimal damageFee = scale2(rs.getBigDecimal("damage_fee_sum"));
                BigDecimal rentalGmv = rentalPaid.subtract(refundedAdv)
                    .add(lateFee).add(damageFee).setScale(2, RoundingMode.HALF_UP);
                return new PeriodMetrics(
                    rentalGmv,
                    scale2(rs.getBigDecimal("sale_gmv")),
                    rs.getLong("rental_orders"),
                    rs.getLong("sale_orders"),
                    0L
                );
            },
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end,
            shopId, start, end
        );
    }

    private ShopCounts queryShopCounts() {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                COUNT(*) AS total_shops,
                COUNT(*) FILTER (WHERE s.status = 'ACTIVE') AS active_shops,
                COUNT(*) FILTER (WHERE s.status = 'SUSPENDED') AS suspended_shops,
                COUNT(*) FILTER (WHERE latest_sub.sub_status = 'TRIALING' OR p.code = 'TRIAL') AS trial_shops
            FROM shops s
            LEFT JOIN LATERAL (
                SELECT sub.plan_id, sub.status AS sub_status
                FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id
                ORDER BY sub.created_at DESC
                LIMIT 1
            ) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            """,
            (rs, rowNum) -> new ShopCounts(
                rs.getLong("total_shops"),
                rs.getLong("active_shops"),
                rs.getLong("trial_shops"),
                rs.getLong("suspended_shops")
            )
        );
    }

    private BigDecimal queryTotalHeldDeposits() {
        BigDecimal held = jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(
                GREATEST(0, deposit_collected - deposit_refunded - LEAST(deposit_collected, late_fee + damage_fee))
            ), 0)
            FROM rental_orders
            WHERE status IN ('IN_PROGRESS', 'PARTIALLY_RETURNED', 'SETTLEMENT_PENDING', 'COMPLETED')
            """,
            BigDecimal.class
        );
        return scale2(held);
    }

    private BigDecimal queryShopHeldDeposits(UUID shopId) {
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

    private OutboxCounts queryOutboxCounts() {
        return jdbcTemplate.queryForObject(
            """
            SELECT
                COUNT(*) FILTER (WHERE status = 'PENDING') AS pending_count,
                COUNT(*) FILTER (WHERE status = 'PROCESSING') AS processing_count,
                COUNT(*) FILTER (WHERE status = 'PUBLISHED') AS published_count,
                COUNT(*) FILTER (WHERE status = 'FAILED') AS failed_count
            FROM outbox_events
            """,
            (rs, rowNum) -> new OutboxCounts(
                rs.getLong("pending_count"),
                rs.getLong("processing_count"),
                rs.getLong("published_count"),
                rs.getLong("failed_count")
            )
        );
    }

    private List<PlatformOverviewResponse.TimeSeriesPoint> queryTimeSeries(
        LocalDate from,
        LocalDate to,
        Timestamp start,
        Timestamp end,
        String granularity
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

        String rentalPaidSql = String.format(
            """
            SELECT date_trunc('%s', pt.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COALESCE(SUM(pt.amount), 0) AS amt
            FROM payment_transactions pt
            WHERE pt.kind = 'COLLECTION'
              AND pt.status = 'VERIFIED'
              AND pt.idempotency_key NOT LIKE '%%:SECURITY_DEPOSIT'
              AND pt.idempotency_key NOT LIKE '%%:EXTRA_CHARGE'
              AND pt.created_at >= ?
              AND pt.created_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(rentalPaidSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.rentalPaid = acc.rentalPaid.add(scale2(rs.getBigDecimal("amt")));
            }
        }, start, end);

        String advRefundSql = String.format(
            """
            SELECT date_trunc('%s', pt.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COALESCE(SUM(pt.amount), 0) AS amt
            FROM payment_transactions pt
            WHERE pt.kind = 'REFUND'
              AND pt.status = 'VERIFIED'
              AND pt.idempotency_key LIKE '%%:ADVANCE_REFUND'
              AND pt.created_at >= ?
              AND pt.created_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(advRefundSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.advRefunded = acc.advRefunded.add(scale2(rs.getBigDecimal("amt")));
            }
        }, start, end);

        String feesSql = String.format(
            """
            SELECT date_trunc('%s', r.settled_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COALESCE(SUM(r.late_fee + r.damage_fee), 0) AS amt
            FROM rental_orders r
            WHERE r.status = 'COMPLETED'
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
        }, start, end);

        String rentalOrdersSql = String.format(
            """
            SELECT date_trunc('%s', COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COUNT(*) AS cnt
            FROM rental_orders r
            WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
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
        }, start, end);

        String saleSql = String.format(
            """
            SELECT date_trunc('%s', so.paid_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COALESCE(SUM(so.paid_amount), 0) AS amt,
                   COUNT(*) AS cnt
            FROM sale_orders so
            WHERE so.paid_at IS NOT NULL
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
                acc.saleGmv = acc.saleGmv.add(scale2(rs.getBigDecimal("amt")));
                acc.ordersCount += rs.getLong("cnt");
            }
        }, start, end);

        String saleRefundSql = String.format(
            """
            SELECT date_trunc('%s', so.refunded_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COALESCE(SUM(so.refunded_amount), 0) AS amt
            FROM sale_orders so
            WHERE so.refunded_amount > 0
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
                acc.saleGmv = acc.saleGmv.subtract(scale2(rs.getBigDecimal("amt")));
            }
        }, start, end);

        String newShopsSql = String.format(
            """
            SELECT date_trunc('%s', s.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket,
                   COUNT(*) AS cnt
            FROM shops s
            WHERE s.created_at >= ?
              AND s.created_at < ?
            GROUP BY 1
            """,
            truncUnit
        );
        jdbcTemplate.query(newShopsSql, rs -> {
            LocalDate b = rs.getDate("bucket").toLocalDate();
            BucketAcc acc = buckets.get(b);
            if (acc != null) {
                acc.newShopsCount += rs.getLong("cnt");
            }
        }, start, end);

        List<PlatformOverviewResponse.TimeSeriesPoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, BucketAcc> entry : buckets.entrySet()) {
            BucketAcc acc = entry.getValue();
            BigDecimal rentalGmv = acc.rentalPaid.subtract(acc.advRefunded)
                .add(acc.rentalFees).setScale(2, RoundingMode.HALF_UP);
            result.add(new PlatformOverviewResponse.TimeSeriesPoint(
                entry.getKey().toString(),
                rentalGmv,
                acc.saleGmv.setScale(2, RoundingMode.HALF_UP),
                acc.ordersCount,
                acc.newShopsCount
            ));
        }
        return result;
    }

    private List<PlatformOverviewResponse.PlanDistributionItem> queryPlanDistribution() {
        return jdbcTemplate.query(
            """
            SELECT
                COALESCE(p.code, 'TRIAL') AS plan_code,
                COALESCE(p.name, 'Dùng thử') AS plan_name,
                COUNT(*) AS shop_count
            FROM shops s
            LEFT JOIN LATERAL (
                SELECT sub.plan_id
                FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id
                ORDER BY sub.created_at DESC
                LIMIT 1
            ) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            GROUP BY 1, 2
            ORDER BY shop_count DESC, plan_code ASC
            """,
            (rs, rowNum) -> new PlatformOverviewResponse.PlanDistributionItem(
                rs.getString("plan_code"),
                rs.getString("plan_name"),
                rs.getLong("shop_count")
            )
        );
    }

    private List<PlatformOverviewResponse.TopShopItem> queryTopShops(Timestamp start, Timestamp end) {
        return jdbcTemplate.query(
            """
            WITH rental_paid AS (
                SELECT pt.shop_id, COALESCE(SUM(pt.amount), 0) AS amt
                FROM payment_transactions pt
                WHERE pt.kind = 'COLLECTION'
                  AND pt.status = 'VERIFIED'
                  AND pt.idempotency_key NOT LIKE '%:SECURITY_DEPOSIT'
                  AND pt.idempotency_key NOT LIKE '%:EXTRA_CHARGE'
                  AND pt.created_at >= ? AND pt.created_at < ?
                GROUP BY pt.shop_id
            ),
            adv_refund AS (
                SELECT pt.shop_id, COALESCE(SUM(pt.amount), 0) AS amt
                FROM payment_transactions pt
                WHERE pt.kind = 'REFUND'
                  AND pt.status = 'VERIFIED'
                  AND pt.idempotency_key LIKE '%:ADVANCE_REFUND'
                  AND pt.created_at >= ? AND pt.created_at < ?
                GROUP BY pt.shop_id
            ),
            rental_fees AS (
                SELECT r.shop_id, COALESCE(SUM(r.late_fee + r.damage_fee), 0) AS amt
                FROM rental_orders r
                WHERE r.status = 'COMPLETED'
                  AND r.settled_at >= ? AND r.settled_at < ?
                GROUP BY r.shop_id
            ),
            rental_cnt AS (
                SELECT r.shop_id, COUNT(*) AS cnt
                FROM rental_orders r
                WHERE r.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
                  AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) >= ?
                  AND COALESCE(r.confirmed_at, r.handed_over_at, r.settled_at, r.created_at) < ?
                GROUP BY r.shop_id
            ),
            sale_agg AS (
                SELECT so.shop_id, COALESCE(SUM(so.paid_amount), 0) AS amt, COUNT(*) AS cnt
                FROM sale_orders so
                WHERE so.paid_at IS NOT NULL
                  AND so.paid_at >= ? AND so.paid_at < ?
                GROUP BY so.shop_id
            ),
            sale_refund_agg AS (
                SELECT so.shop_id, COALESCE(SUM(so.refunded_amount), 0) AS amt
                FROM sale_orders so
                WHERE so.refunded_amount > 0
                  AND so.refunded_at IS NOT NULL
                  AND so.refunded_at >= ? AND so.refunded_at < ?
                GROUP BY so.shop_id
            )
            SELECT
                s.id AS shop_id,
                s.slug,
                s.name,
                s.status,
                COALESCE(p.code, 'TRIAL') AS plan_code,
                ((COALESCE(rp.amt, 0) - COALESCE(ar.amt, 0))
                    + COALESCE(rf.amt, 0)
                    + COALESCE(sa.amt, 0)
                    - COALESCE(sra.amt, 0)) AS gmv,
                (COALESCE(rc.cnt, 0) + COALESCE(sa.cnt, 0)) AS orders_count
            FROM shops s
            LEFT JOIN LATERAL (
                SELECT sub.plan_id
                FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id
                ORDER BY sub.created_at DESC
                LIMIT 1
            ) latest_sub ON TRUE
            LEFT JOIN saas_plans p ON p.id = latest_sub.plan_id
            LEFT JOIN rental_paid rp ON rp.shop_id = s.id
            LEFT JOIN adv_refund ar ON ar.shop_id = s.id
            LEFT JOIN rental_fees rf ON rf.shop_id = s.id
            LEFT JOIN rental_cnt rc ON rc.shop_id = s.id
            LEFT JOIN sale_agg sa ON sa.shop_id = s.id
            LEFT JOIN sale_refund_agg sra ON sra.shop_id = s.id
            ORDER BY gmv DESC, orders_count DESC, s.created_at ASC
            LIMIT 8
            """,
            (rs, rowNum) -> new PlatformOverviewResponse.TopShopItem(
                rs.getObject("shop_id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("status"),
                rs.getString("plan_code"),
                scale2(rs.getBigDecimal("gmv")),
                rs.getLong("orders_count")
            ),
            start, end,
            start, end,
            start, end,
            start, end,
            start, end,
            start, end
        );
    }

    private List<PlatformOverviewResponse.QuotaAlertItem> queryQuotaAlerts() {
        List<PlatformOverviewResponse.QuotaAlertItem> all = jdbcTemplate.query(
            """
            SELECT
                s.id AS shop_id,
                s.slug,
                s.name,
                COALESCE(p.code, 'TRIAL') AS plan_code,
                COALESCE(p.product_limit, 0) AS product_limit,
                COALESCE(p.staff_limit, 0) AS staff_limit,
                (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.id) AS product_used,
                (SELECT COUNT(*) FROM shop_memberships m WHERE m.shop_id = s.id AND m.status = 'ACTIVE') AS staff_used
            FROM shops s
            LEFT JOIN LATERAL (
                SELECT sub.plan_id
                FROM shop_subscriptions sub
                WHERE sub.shop_id = s.id
                ORDER BY sub.created_at DESC
                LIMIT 1
            ) latest_sub ON TRUE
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
                    rs.getObject("shop_id", UUID.class),
                    rs.getString("slug"),
                    rs.getString("name"),
                    rs.getString("plan_code"),
                    productUsed,
                    productLimit,
                    productPct,
                    staffUsed,
                    staffLimit,
                    staffPct
                );
            }
        );

        return all.stream()
            .filter(item -> item.productUsagePercent() >= 80 || item.staffUsagePercent() >= 80)
            .sorted(Comparator.comparingInt(
                (PlatformOverviewResponse.QuotaAlertItem item) ->
                    Math.max(item.productUsagePercent(), item.staffUsagePercent())
            ).reversed())
            .toList();
    }

    private PlatformSystemDtos.OutboxEventItem mapOutboxItem(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp nextAttempt = rs.getTimestamp("next_attempt_at");
        Timestamp published = rs.getTimestamp("published_at");
        return new PlatformSystemDtos.OutboxEventItem(
            rs.getObject("id", UUID.class),
            rs.getObject("shop_id", UUID.class),
            rs.getString("event_type"),
            rs.getString("status"),
            rs.getInt("attempts"),
            rs.getTimestamp("created_at").toInstant(),
            nextAttempt != null ? nextAttempt.toInstant() : null,
            published != null ? published.toInstant() : null
        );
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

    private static BigDecimal scale2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record DateRange(LocalDate from, LocalDate to, LocalDate prevFrom, LocalDate prevTo) {}

    private record PeriodMetrics(
        BigDecimal rentalGmv,
        BigDecimal saleGmv,
        long rentalOrders,
        long saleOrders,
        long newShopsCount
    ) {}

    private record ShopCounts(long totalShops, long activeShops, long trialShops, long suspendedShops) {}

    private record OutboxCounts(long pendingCount, long processingCount, long publishedCount, long failedCount) {}

    private record ShopMeta(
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

    private static final class BucketAcc {
        BigDecimal rentalPaid = BigDecimal.ZERO;
        BigDecimal advRefunded = BigDecimal.ZERO;
        BigDecimal rentalFees = BigDecimal.ZERO;
        BigDecimal saleGmv = BigDecimal.ZERO;
        long ordersCount = 0;
        long newShopsCount = 0;
    }
}
