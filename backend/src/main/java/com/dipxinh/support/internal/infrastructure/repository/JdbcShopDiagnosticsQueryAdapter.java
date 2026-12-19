package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.application.port.out.ShopDiagnosticsQueryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Repository
public class JdbcShopDiagnosticsQueryAdapter implements ShopDiagnosticsQueryPort {

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public JdbcShopDiagnosticsQueryAdapter(JdbcTemplate jdbcTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public ShopDiagnosticsSnapshot fetchDiagnostics(UUID shopId) {
        String shopStatus = jdbcTemplate.query(
            "SELECT status FROM shops WHERE id = ?",
            rs -> rs.next() ? rs.getString("status") : "UNKNOWN",
            shopId
        );

        String[] planHolder = {"NONE", "Chưa có gói", "UNKNOWN"};
        Instant[] endsHolder = {null};
        jdbcTemplate.query(
            """
            SELECT sp.code, sp.name, ss.status, ss.ends_at
            FROM shop_subscriptions ss
            JOIN saas_plans sp ON sp.id = ss.plan_id
            WHERE ss.shop_id = ?
            ORDER BY ss.created_at DESC
            LIMIT 1
            """,
            rs -> {
                planHolder[0] = rs.getString("code");
                planHolder[1] = rs.getString("name");
                planHolder[2] = rs.getString("status");
                Timestamp ts = rs.getTimestamp("ends_at");
                if (ts != null) {
                    endsHolder[0] = ts.toInstant();
                }
            },
            shopId
        );

        Timestamp since24h = Timestamp.from(Instant.now(clock).minus(24, ChronoUnit.HOURS));
        Integer failedOutbox24h = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM outbox_events
            WHERE shop_id = ? AND status = 'FAILED' AND created_at >= ?
            """,
            Integer.class,
            shopId,
            since24h
        );
        Integer openRentals = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM rental_orders
            WHERE shop_id = ? AND status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
            """,
            Integer.class,
            shopId
        );
        Integer openSales = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM sale_orders
            WHERE shop_id = ? AND status IN ('PENDING_PAYMENT', 'PAID')
            """,
            Integer.class,
            shopId
        );
        Integer publishedProducts = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM products
            WHERE shop_id = ? AND is_published = true AND archived_at IS NULL
            """,
            Integer.class,
            shopId
        );

        return new ShopDiagnosticsSnapshot(
            shopId,
            shopStatus != null ? shopStatus : "UNKNOWN",
            planHolder[0],
            planHolder[1],
            planHolder[2],
            endsHolder[0],
            failedOutbox24h != null ? failedOutbox24h : 0,
            openRentals != null ? openRentals : 0,
            openSales != null ? openSales : 0,
            publishedProducts != null ? publishedProducts : 0
        );
    }
}
