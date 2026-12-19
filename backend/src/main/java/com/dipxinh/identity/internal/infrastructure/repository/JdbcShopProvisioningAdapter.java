package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcShopProvisioningAdapter implements ShopProvisioningPort {

    private final JdbcTemplate jdbcTemplate;
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    public JdbcShopProvisioningAdapter(
        JdbcTemplate jdbcTemplate,
        EntityManager entityManager,
        ObjectMapper objectMapper
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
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
                (SELECT COUNT(*) FROM products pr WHERE pr.shop_id = s.shop_id AND pr.archived_at IS NULL) AS product_used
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

    @Override
    public List<SaasPlanInfo> listActivePlans() {
        return jdbcTemplate.query(
            """
            SELECT id, code, name, staff_limit, product_limit, price_per_month, is_active
            FROM saas_plans
            WHERE is_active = true
            ORDER BY COALESCE(price_per_month, 0) ASC, staff_limit ASC
            """,
            (rs, rowNum) -> new SaasPlanInfo(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("staff_limit"),
                rs.getInt("product_limit"),
                rs.getBigDecimal("price_per_month"),
                rs.getBoolean("is_active")
            )
        );
    }

    @Override
    public List<SaasPlanInfo> listAllPlans() {
        return jdbcTemplate.query(
            """
            SELECT id, code, name, staff_limit, product_limit, price_per_month, is_active
            FROM saas_plans
            ORDER BY COALESCE(price_per_month, 0) ASC, staff_limit ASC, code ASC
            """,
            (rs, rowNum) -> new SaasPlanInfo(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("staff_limit"),
                rs.getInt("product_limit"),
                rs.getBigDecimal("price_per_month"),
                rs.getBoolean("is_active")
            )
        );
    }

    @Override
    public Optional<SaasPlanInfo> findPlanById(UUID planId) {
        List<SaasPlanInfo> rows = jdbcTemplate.query(
            """
            SELECT id, code, name, staff_limit, product_limit, price_per_month, is_active
            FROM saas_plans
            WHERE id = ?
            LIMIT 1
            """,
            (rs, rowNum) -> new SaasPlanInfo(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("staff_limit"),
                rs.getInt("product_limit"),
                rs.getBigDecimal("price_per_month"),
                rs.getBoolean("is_active")
            ),
            planId
        );
        return rows.stream().findFirst();
    }

    @Override
    public SaasPlanInfo createPlan(
        String code,
        String name,
        int staffLimit,
        int productLimit,
        java.math.BigDecimal pricePerMonth,
        boolean isActive
    ) {
        UUID id = UUID.randomUUID();
        try {
            jdbcTemplate.update(
                """
                INSERT INTO saas_plans (id, code, name, staff_limit, product_limit, rental_unit_limit, price_per_month, is_active)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                code,
                name,
                staffLimit,
                productLimit,
                productLimit,
                pricePerMonth,
                isActive
            );
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("PLAN_CODE_EXISTS", "Mã gói dịch vụ đã tồn tại: " + code);
        }
        return findPlanById(id)
            .orElseThrow(() -> new IllegalStateException("Inserted plan not found: " + id));
    }

    @Override
    public SaasPlanInfo updatePlan(
        UUID planId,
        String name,
        int staffLimit,
        int productLimit,
        java.math.BigDecimal pricePerMonth,
        boolean isActive
    ) {
        int updated = jdbcTemplate.update(
            """
            UPDATE saas_plans
            SET name = ?,
                staff_limit = ?,
                product_limit = ?,
                rental_unit_limit = ?,
                price_per_month = ?,
                is_active = ?
            WHERE id = ?
            """,
            name,
            staffLimit,
            productLimit,
            productLimit,
            pricePerMonth,
            isActive,
            planId
        );
        if (updated == 0) {
            throw new ResourceNotFoundException("PLAN_NOT_FOUND", "Không tìm thấy gói dịch vụ");
        }
        return findPlanById(planId)
            .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Không tìm thấy gói dịch vụ"));
    }

    @Override
    public Optional<SaasPlanInfo> findActivePlanByCode(String planCode) {
        List<SaasPlanInfo> rows = jdbcTemplate.query(
            """
            SELECT id, code, name, staff_limit, product_limit, price_per_month, is_active
            FROM saas_plans
            WHERE UPPER(code) = UPPER(?)
              AND is_active = true
            LIMIT 1
            """,
            (rs, rowNum) -> new SaasPlanInfo(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("staff_limit"),
                rs.getInt("product_limit"),
                rs.getBigDecimal("price_per_month"),
                rs.getBoolean("is_active")
            ),
            planCode
        );
        return rows.stream().findFirst();
    }

    @Override
    public void updateShopPlan(UUID shopId, UUID planId, String planCode, Instant now) {
        String targetStatus = "TRIAL".equalsIgnoreCase(planCode) ? "TRIALING" : "ACTIVE";
        List<UUID> existingIds = jdbcTemplate.query(
            """
            SELECT id
            FROM shop_subscriptions
            WHERE shop_id = ?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            shopId
        );

        if (existingIds.isEmpty()) {
            jdbcTemplate.update(
                """
                INSERT INTO shop_subscriptions (shop_id, plan_id, status, starts_at, ends_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                shopId,
                planId,
                targetStatus,
                Timestamp.from(now),
                Timestamp.from(now.plus(30, ChronoUnit.DAYS)),
                Timestamp.from(now)
            );
        } else {
            jdbcTemplate.update(
                """
                UPDATE shop_subscriptions
                SET plan_id = ?,
                    status = ?
                WHERE id = ?
                """,
                planId,
                targetStatus,
                existingIds.get(0)
            );
        }
    }

    @Override
    public void extendLatestSubscription(UUID shopId, Instant newEndsAt, String newStatus, Instant now) {
        List<UUID> existingIds = jdbcTemplate.query(
            """
            SELECT id
            FROM shop_subscriptions
            WHERE shop_id = ?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            shopId
        );

        if (existingIds.isEmpty()) {
            jdbcTemplate.update(
                """
                INSERT INTO shop_subscriptions (shop_id, plan_id, status, starts_at, ends_at, created_at)
                SELECT ?, p.id, ?, ?, ?, ?
                FROM saas_plans p
                WHERE p.code = 'TRIAL'
                LIMIT 1
                """,
                shopId,
                newStatus,
                Timestamp.from(now),
                Timestamp.from(newEndsAt),
                Timestamp.from(now)
            );
        } else {
            jdbcTemplate.update(
                """
                UPDATE shop_subscriptions
                SET ends_at = ?,
                    status = ?
                WHERE id = ?
                """,
                Timestamp.from(newEndsAt),
                newStatus,
                existingIds.get(0)
            );
        }
    }

    @Override
    public void recordAuditLog(
        UUID shopId,
        UUID actorUserId,
        String action,
        String aggregateType,
        UUID aggregateId,
        Map<String, Object> beforeData,
        Map<String, Object> afterData
    ) {
        jdbcTemplate.update(
            """
            INSERT INTO audit_logs (
                shop_id, actor_user_id, action, aggregate_type, aggregate_id,
                before_data, after_data, occurred_at
            )
            VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), now())
            """,
            shopId,
            actorUserId,
            action,
            aggregateType,
            aggregateId,
            toJsonOrNull(beforeData),
            toJsonOrNull(afterData)
        );
    }

    private String toJsonOrNull(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize audit log payload", ex);
        }
    }
}
