package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.web.dto.CashflowLedgerResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ShopCashflowLedgerService {

    private static final int MAX_RANGE_DAYS = 366;
    private static final int MAX_EXPORT_ROWS = 5000;
    private static final DateTimeFormatter CSV_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public ShopCashflowLedgerService(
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
    public CashflowLedgerResponse getLedger(
        UUID shopId,
        UUID actorUserId,
        LocalDate fromDate,
        LocalDate toDate,
        String typeParam,
        String methodParam,
        String q,
        int page,
        int size
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
        DateRange range = resolveDateRange(fromDate, toDate, zoneId);
        String typeFilter = normalizeType(typeParam);
        String methodFilter = normalizeMethod(methodParam);
        String search = q == null ? "" : q.trim();

        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        FilterQuery filterQuery = buildFilterQuery(
            shopId,
            Timestamp.from(range.from().atStartOfDay(zoneId).toInstant()),
            Timestamp.from(range.to().plusDays(1).atStartOfDay(zoneId).toInstant()),
            typeFilter,
            methodFilter,
            search
        );

        String aggSql = filterQuery.cteSql() + """
            SELECT
                COUNT(*) AS total_count,
                COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount ELSE 0 END), 0) AS total_in,
                COALESCE(SUM(CASE WHEN direction = 'OUT' THEN amount ELSE 0 END), 0) AS total_out
            FROM filtered_ledger
            """;

        LedgerTotals totals = jdbcTemplate.queryForObject(
            aggSql,
            (rs, rowNum) -> new LedgerTotals(
                rs.getLong("total_count"),
                scale2(rs.getBigDecimal("total_in")),
                scale2(rs.getBigDecimal("total_out"))
            ),
            filterQuery.params().toArray()
        );

        long totalElements = totals != null ? totals.totalCount() : 0L;
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        BigDecimal totalIn = totals != null ? totals.totalIn() : scale2(BigDecimal.ZERO);
        BigDecimal totalOut = totals != null ? totals.totalOut() : scale2(BigDecimal.ZERO);
        BigDecimal netAmount = totalIn.subtract(totalOut).setScale(2, RoundingMode.HALF_UP);

        List<Object> pageParams = new ArrayList<>(filterQuery.params());
        pageParams.add(safeSize);
        pageParams.add(safePage * safeSize);

        String itemsSql = filterQuery.cteSql() + """
            SELECT id, occurred_at, order_type, order_id, order_code, customer_name,
                   direction, category, method, amount, external_reference
            FROM filtered_ledger
            ORDER BY occurred_at DESC, id DESC
            LIMIT ? OFFSET ?
            """;

        List<CashflowLedgerResponse.LedgerEntry> items = jdbcTemplate.query(
            itemsSql,
            (rs, rowNum) -> new CashflowLedgerResponse.LedgerEntry(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("order_type"),
                rs.getObject("order_id", UUID.class),
                rs.getString("order_code"),
                rs.getString("customer_name"),
                rs.getString("direction"),
                rs.getString("category"),
                rs.getString("method"),
                scale2(rs.getBigDecimal("amount")),
                rs.getString("external_reference")
            ),
            pageParams.toArray()
        );

        return new CashflowLedgerResponse(
            range.from().toString(),
            range.to().toString(),
            safePage,
            safeSize,
            totalElements,
            totalPages,
            totalIn,
            totalOut,
            netAmount,
            items
        );
    }

    @Transactional(readOnly = true)
    public CsvExportPayload exportCsv(
        UUID shopId,
        UUID actorUserId,
        LocalDate fromDate,
        LocalDate toDate,
        String typeParam,
        String methodParam,
        String q
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ZoneId zoneId = resolveZone(shop.timeZone());
        DateRange range = resolveDateRange(fromDate, toDate, zoneId);
        String typeFilter = normalizeType(typeParam);
        String methodFilter = normalizeMethod(methodParam);
        String search = q == null ? "" : q.trim();

        FilterQuery filterQuery = buildFilterQuery(
            shopId,
            Timestamp.from(range.from().atStartOfDay(zoneId).toInstant()),
            Timestamp.from(range.to().plusDays(1).atStartOfDay(zoneId).toInstant()),
            typeFilter,
            methodFilter,
            search
        );

        List<Object> exportParams = new ArrayList<>(filterQuery.params());
        exportParams.add(MAX_EXPORT_ROWS);

        String itemsSql = filterQuery.cteSql() + """
            SELECT id, occurred_at, order_type, order_id, order_code, customer_name,
                   direction, category, method, amount, external_reference
            FROM filtered_ledger
            ORDER BY occurred_at DESC, id DESC
            LIMIT ?
            """;

        List<CashflowLedgerResponse.LedgerEntry> rows = jdbcTemplate.query(
            itemsSql,
            (rs, rowNum) -> new CashflowLedgerResponse.LedgerEntry(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("order_type"),
                rs.getObject("order_id", UUID.class),
                rs.getString("order_code"),
                rs.getString("customer_name"),
                rs.getString("direction"),
                rs.getString("category"),
                rs.getString("method"),
                scale2(rs.getBigDecimal("amount")),
                rs.getString("external_reference")
            ),
            exportParams.toArray()
        );

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("Thời gian,Mã đơn,Loại đơn,Khách hàng,Hạng mục,Chiều tiền,Phương thức,Số tiền (VND),Mã tham chiếu\n");

        for (CashflowLedgerResponse.LedgerEntry row : rows) {
            String formattedTime = CSV_TIME_FMT.format(row.occurredAt().atZone(zoneId));
            String orderTypeLabel = "RENTAL".equals(row.orderType()) ? "Thuê" : "Bán";
            String directionLabel = "IN".equals(row.direction()) ? "Thu (+)" : "Chi (-)";
            String methodLabel = "BANK_TRANSFER".equals(row.method()) ? "Chuyển khoản" : "Tiền mặt";
            String categoryLabel = mapCategoryLabel(row.category());
            String signedAmount = ("OUT".equals(row.direction()) ? "-" : "")
                + row.amount().setScale(0, RoundingMode.HALF_UP).toPlainString();

            sb.append(csvCell(formattedTime)).append(',')
              .append(csvCell(row.orderCode())).append(',')
              .append(csvCell(orderTypeLabel)).append(',')
              .append(csvCell(row.customerName())).append(',')
              .append(csvCell(categoryLabel)).append(',')
              .append(csvCell(directionLabel)).append(',')
              .append(csvCell(methodLabel)).append(',')
              .append(csvCell(signedAmount)).append(',')
              .append(csvCell(row.externalReference() != null ? row.externalReference() : ""))
              .append('\n');
        }

        String filename = String.format("so-quy-%s-%s.csv", range.from(), range.to());
        return new CsvExportPayload(filename, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    public record CsvExportPayload(String filename, byte[] bytes) {}

    private record LedgerTotals(long totalCount, BigDecimal totalIn, BigDecimal totalOut) {}

    private record DateRange(LocalDate from, LocalDate to) {}

    private record FilterQuery(String cteSql, List<Object> params) {}

    private FilterQuery buildFilterQuery(
        UUID shopId,
        Timestamp start,
        Timestamp end,
        String typeFilter,
        String methodFilter,
        String search
    ) {
        StringBuilder cte = new StringBuilder("""
            WITH unified_ledger AS (
                SELECT
                    pt.id,
                    pt.created_at AS occurred_at,
                    'RENTAL'::text AS order_type,
                    pt.order_id,
                    r.public_code AS order_code,
                    c.contact_name AS customer_name,
                    CASE WHEN pt.kind = 'REFUND' THEN 'OUT' ELSE 'IN' END AS direction,
                    CASE
                        WHEN pt.idempotency_key LIKE '%:ADVANCE' THEN 'ADVANCE'
                        WHEN pt.idempotency_key LIKE '%:RENTAL_BALANCE' THEN 'RENTAL_BALANCE'
                        WHEN pt.idempotency_key LIKE '%:SECURITY_DEPOSIT' THEN 'SECURITY_DEPOSIT'
                        WHEN pt.idempotency_key LIKE '%:EXTRA_CHARGE' THEN 'EXTRA_CHARGE'
                        WHEN pt.idempotency_key LIKE '%:DEP_REFUND_TX' THEN 'DEPOSIT_REFUND'
                        WHEN pt.idempotency_key LIKE '%:ADVANCE_REFUND' THEN 'ADVANCE_REFUND'
                        WHEN pt.kind = 'REFUND' THEN 'DEPOSIT_REFUND'
                        ELSE 'RENTAL_BALANCE'
                    END AS category,
                    pt.kind::text AS tx_type,
                    pt.method::text AS method,
                    pt.amount,
                    pt.external_reference
                FROM payment_transactions pt
                JOIN rental_orders r ON r.shop_id = pt.shop_id AND r.id = pt.order_id
                JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
                WHERE pt.shop_id = ?
                  AND pt.status = 'VERIFIED'
                  AND pt.created_at >= ?
                  AND pt.created_at < ?

                UNION ALL

                SELECT
                    so.id,
                    so.paid_at AS occurred_at,
                    'SALE'::text AS order_type,
                    so.id AS order_id,
                    so.public_code AS order_code,
                    c.contact_name AS customer_name,
                    'IN'::text AS direction,
                    'SALE_PAYMENT'::text AS category,
                    'SALE'::text AS tx_type,
                    so.payment_method::text AS method,
                    so.paid_amount AS amount,
                    so.transfer_proof_ref AS external_reference
                FROM sale_orders so
                JOIN customer_profiles c ON c.shop_id = so.shop_id AND c.id = so.customer_id
                WHERE so.shop_id = ?
                  AND so.paid_at IS NOT NULL
                  AND so.paid_at >= ?
                  AND so.paid_at < ?

                UNION ALL

                SELECT
                    so.id,
                    so.refunded_at AS occurred_at,
                    'SALE'::text AS order_type,
                    so.id AS order_id,
                    so.public_code AS order_code,
                    c.contact_name AS customer_name,
                    'OUT'::text AS direction,
                    'SALE_REFUND'::text AS category,
                    'REFUND'::text AS tx_type,
                    COALESCE(
                        so.refund_method,
                        CASE WHEN so.payment_method = 'BANK_TRANSFER' THEN 'BANK_TRANSFER' ELSE 'CASH' END
                    )::text AS method,
                    so.refunded_amount AS amount,
                    so.cancel_reason AS external_reference
                FROM sale_orders so
                JOIN customer_profiles c ON c.shop_id = so.shop_id AND c.id = so.customer_id
                WHERE so.shop_id = ?
                  AND so.refunded_amount > 0
                  AND so.refunded_at IS NOT NULL
                  AND so.refunded_at >= ?
                  AND so.refunded_at < ?
            ),
            filtered_ledger AS (
                SELECT *
                FROM unified_ledger
                WHERE 1 = 1
            """);

        List<Object> params = new ArrayList<>();
        params.add(shopId);
        params.add(start);
        params.add(end);
        params.add(shopId);
        params.add(start);
        params.add(end);
        params.add(shopId);
        params.add(start);
        params.add(end);

        if (!"ALL".equals(typeFilter)) {
            cte.append(" AND tx_type = ?");
            params.add(typeFilter);
        }
        if (!"ALL".equals(methodFilter)) {
            cte.append(" AND method = ?");
            params.add(methodFilter);
        }
        if (!search.isBlank()) {
            cte.append(" AND (LOWER(order_code) LIKE ? OR LOWER(customer_name) LIKE ?)");
            String pattern = "%" + search.toLowerCase(Locale.ROOT) + "%";
            params.add(pattern);
            params.add(pattern);
        }

        cte.append(") ");
        return new FilterQuery(cte.toString(), params);
    }

    private DateRange resolveDateRange(LocalDate fromDate, LocalDate toDate, ZoneId zoneId) {
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.withDayOfMonth(1);

        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Ngày bắt đầu không được sau ngày kết thúc");
        }
        long spanDays = ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1;
        if (spanDays > MAX_RANGE_DAYS) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "Khoảng thời gian sổ quỹ tối đa 366 ngày");
        }
        return new DateRange(effectiveFrom, effectiveTo);
    }

    private static String normalizeType(String typeParam) {
        if (typeParam == null || typeParam.isBlank()) {
            return "ALL";
        }
        String normalized = typeParam.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("ALL") && !normalized.equals("COLLECTION")
            && !normalized.equals("REFUND") && !normalized.equals("SALE")) {
            throw new BusinessRuleException("INVALID_LEDGER_TYPE", "Loại giao dịch không hợp lệ");
        }
        return normalized;
    }

    private static String normalizeMethod(String methodParam) {
        if (methodParam == null || methodParam.isBlank()) {
            return "ALL";
        }
        String normalized = methodParam.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("ALL") && !normalized.equals("CASH") && !normalized.equals("BANK_TRANSFER")) {
            throw new BusinessRuleException("INVALID_PAYMENT_METHOD", "Phương thức thanh toán không hợp lệ");
        }
        return normalized;
    }

    private static String mapCategoryLabel(String category) {
        return switch (category) {
            case "ADVANCE" -> "Cọc giữ lịch 30%";
            case "RENTAL_BALANCE" -> "Thu tiền thuê 70%";
            case "SECURITY_DEPOSIT" -> "Cọc thế chân";
            case "EXTRA_CHARGE" -> "Thu thêm trễ/hỏng";
            case "DEPOSIT_REFUND" -> "Hoàn cọc thế chân";
            case "ADVANCE_REFUND" -> "Hoàn cọc hủy đơn";
            case "SALE_PAYMENT" -> "Thanh toán đơn bán";
            case "SALE_REFUND" -> "Hoàn tiền hủy đơn bán";
            default -> category;
        };
    }

    static String csvCell(String raw) {
        String value = raw == null ? "" : raw;
        if (!value.isEmpty()) {
            char first = value.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                value = "'" + value;
            }
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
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
}
