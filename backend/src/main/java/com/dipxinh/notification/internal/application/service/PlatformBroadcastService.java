package com.dipxinh.notification.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class PlatformBroadcastService {

    public record BroadcastResult(int shopCount, int recipientCount) {}

    private record TargetRecipient(UUID shopId, UUID userId) {}

    private final TenantGuard tenantGuard;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PlatformBroadcastService(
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

    @Transactional
    public BroadcastResult broadcastAnnouncement(
        UUID actorUserId,
        String targetScope,
        UUID shopId,
        String title,
        String message
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        String normalizedScope = targetScope == null ? "" : targetScope.trim().toUpperCase();
        if (!"ALL_ACTIVE_SHOPS".equals(normalizedScope) && !"SINGLE_SHOP".equals(normalizedScope)) {
            throw new BusinessRuleException("INVALID_BROADCAST_SCOPE", "Phạm vi gửi chỉ hỗ trợ ALL_ACTIVE_SHOPS hoặc SINGLE_SHOP");
        }

        List<TargetRecipient> recipients;
        if ("SINGLE_SHOP".equals(normalizedScope)) {
            if (shopId == null) {
                throw new BusinessRuleException("SHOP_ID_REQUIRED", "Vui lòng chọn cửa hàng nhận thông báo");
            }
            Boolean shopExists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM shops WHERE id = ?)",
                Boolean.class,
                shopId
            );
            if (!Boolean.TRUE.equals(shopExists)) {
                throw new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng");
            }
            recipients = jdbcTemplate.query(
                """
                SELECT DISTINCT m.shop_id, m.user_id
                FROM shop_memberships m
                JOIN shop_roles r ON r.id = m.role_id
                WHERE m.shop_id = ?
                  AND m.status = 'ACTIVE'
                  AND r.code IN ('OWNER', 'MANAGER')
                """,
                (rs, rowNum) -> new TargetRecipient(
                    rs.getObject("shop_id", UUID.class),
                    rs.getObject("user_id", UUID.class)
                ),
                shopId
            );
        } else {
            recipients = jdbcTemplate.query(
                """
                SELECT DISTINCT m.shop_id, m.user_id
                FROM shop_memberships m
                JOIN shop_roles r ON r.id = m.role_id
                JOIN shops s ON s.id = m.shop_id
                WHERE s.status = 'ACTIVE'
                  AND m.status = 'ACTIVE'
                  AND r.code = 'OWNER'
                """,
                (rs, rowNum) -> new TargetRecipient(
                    rs.getObject("shop_id", UUID.class),
                    rs.getObject("user_id", UUID.class)
                )
            );
        }

        String payloadJson;
        String auditAfterJson;
        try {
            payloadJson = objectMapper.writeValueAsString(Map.of(
                "title", title.trim(),
                "message", message.trim(),
                "source", "PLATFORM_ADMIN"
            ));
            auditAfterJson = objectMapper.writeValueAsString(Map.of(
                "targetScope", normalizedScope,
                "shopId", shopId != null ? shopId.toString() : "",
                "title", title.trim(),
                "recipientCount", recipients.size()
            ));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize broadcast payload", ex);
        }

        Instant now = Instant.now(clock);
        Timestamp sentAt = Timestamp.from(now);
        Set<UUID> distinctShops = new HashSet<>();

        for (TargetRecipient recipient : recipients) {
            distinctShops.add(recipient.shopId());
            UUID notifId = UUID.randomUUID();
            jdbcTemplate.update(
                """
                INSERT INTO notifications (
                    id, shop_id, recipient_user_id, channel, template_code,
                    payload, status, dedupe_key, sent_at, created_at
                )
                VALUES (?, ?, ?, 'IN_APP', 'PLATFORM_ANNOUNCEMENT', CAST(? AS jsonb), 'SENT', ?, ?, ?)
                """,
                notifId,
                recipient.shopId(),
                recipient.userId(),
                payloadJson,
                "PLATFORM_ANNOUNCEMENT:" + notifId,
                sentAt,
                sentAt
            );
        }

        jdbcTemplate.update(
            """
            INSERT INTO audit_logs (
                shop_id, actor_user_id, action, aggregate_type, aggregate_id,
                after_data, occurred_at
            )
            VALUES (?, ?, 'PLATFORM_BROADCAST_NOTIFICATION', 'NOTIFICATION', ?, CAST(? AS jsonb), now())
            """,
            shopId,
            actorUserId,
            shopId,
            auditAfterJson
        );

        return new BroadcastResult(distinctShops.size(), recipients.size());
    }
}
