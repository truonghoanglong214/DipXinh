package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcShopProvisioningAdapter implements ShopProvisioningPort {

    private final JdbcTemplate jdbcTemplate;
    private final EntityManager entityManager;

    public JdbcShopProvisioningAdapter(JdbcTemplate jdbcTemplate, EntityManager entityManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.entityManager = entityManager;
    }

    @Override
    public void initializeDefaultFittingAndSubscription(UUID shopId, Instant now) {
        // Flush pending JPA entities (shops, roles, memberships) before raw JDBC inserts
        entityManager.flush();
        jdbcTemplate.update(
            """
            INSERT INTO fitting_policies (shop_id, slot_minutes, capacity, buffer_minutes, schedule_rules)
            VALUES (?, 30, 2, 0, '{}'::jsonb)
            ON CONFLICT (shop_id) DO NOTHING
            """,
            shopId
        );

        Instant trialEndsAt = now.plus(30, ChronoUnit.DAYS);
        jdbcTemplate.update(
            """
            INSERT INTO shop_subscriptions (shop_id, plan_id, status, starts_at, ends_at, created_at)
            SELECT ?, p.id, 'TRIALING', ?, ?, ?
            FROM saas_plans p
            WHERE p.code = 'TRIAL'
            LIMIT 1
            """,
            shopId,
            Timestamp.from(now),
            Timestamp.from(trialEndsAt),
            Timestamp.from(now)
        );
    }

    @Override
    public Optional<ShopQuotaInfo> findShopQuota(UUID shopId) {
        List<ShopQuotaInfo> rows = jdbcTemplate.query(
            """
            SELECT
                p.code AS plan_code,
                p.name AS plan_name,
                s.status AS sub_status,
                s.starts_at,
                s.ends_at,
                p.staff_limit,
                p.product_limit,
                (SELECT COUNT(*) FROM shop_memberships m WHERE m.shop_id = s.shop_id AND m.status = 'ACTIVE') AS staff_used,
                (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.shop_id) AS product_used
            FROM shop_subscriptions s
            JOIN saas_plans p ON p.id = s.plan_id
            WHERE s.shop_id = ?
            ORDER BY s.created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> new ShopQuotaInfo(
                rs.getString("plan_code"),
                rs.getString("plan_name"),
                rs.getString("sub_status"),
                rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("ends_at").toInstant(),
                rs.getInt("staff_limit"),
                rs.getInt("product_limit"),
                rs.getLong("staff_used"),
                rs.getLong("product_used")
            ),
            shopId
        );

        return rows.stream().findFirst();
    }
}
