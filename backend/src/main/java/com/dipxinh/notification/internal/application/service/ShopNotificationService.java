package com.dipxinh.notification.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopPlanQuotaExceededEvent;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.notification.internal.infrastructure.entity.NotificationEntity;
import com.dipxinh.notification.internal.infrastructure.repository.SpringDataNotificationRepository;
import com.dipxinh.notification.internal.web.dto.NotificationResponse;
import com.dipxinh.shared.event.ShopNotificationRequestEvent;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ShopNotificationService implements ShopNotificationApi {

    private static final String CHANNEL_IN_APP = "IN_APP";

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final SpringDataNotificationRepository notificationRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ShopNotificationService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        SpringDataNotificationRepository notificationRepo,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.notificationRepo = notificationRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onShopNotificationRequest(ShopNotificationRequestEvent event) {
        if (event == null) {
            return;
        }
        notifyShopStaff(event.shopId(), event.templateCode(), event.aggregateId(), event.payload());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyShopStaff(UUID shopId, String templateCode, UUID aggregateId, Map<String, Object> payload) {
        List<UUID> recipientIds = shopDirectory.findActiveStaffUserIds(shopId);
        if (recipientIds.isEmpty()) {
            return;
        }
        String payloadJson = serializePayload(payload);
        Instant now = Instant.now(clock);
        String refId = aggregateId != null ? aggregateId.toString() : UUID.randomUUID().toString();

        for (UUID recipientId : recipientIds) {
            String dedupeKey = truncateKey(templateCode + ":" + refId + ":" + recipientId);
            notificationRepo.insertInAppIgnoreConflict(
                UUID.randomUUID(),
                shopId,
                recipientId,
                templateCode,
                payloadJson,
                dedupeKey,
                now
            );
        }
    }

    @Transactional(readOnly = true)
    public NotificationResponse.NotificationListResponse listNotifications(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);

        List<NotificationEntity> entities = notificationRepo
            .findTop50ByShopIdAndRecipientUserIdAndChannelOrderByCreatedAtDesc(shopId, actorUserId, CHANNEL_IN_APP);
        long unreadCount = notificationRepo
            .countByShopIdAndRecipientUserIdAndChannelAndStatus(shopId, actorUserId, CHANNEL_IN_APP, "SENT");

        List<NotificationResponse> items = entities.stream()
            .map(this::toResponse)
            .toList();

        return new NotificationResponse.NotificationListResponse(unreadCount, items);
    }

    @Transactional
    public NotificationResponse markRead(UUID shopId, UUID notificationId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        NotificationEntity entity = notificationRepo
            .findByIdAndShopIdAndRecipientUserId(notificationId, shopId, actorUserId)
            .orElseThrow(() -> new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Không tìm thấy thông báo"));

        if (!"READ".equals(entity.getStatus())) {
            entity.markRead();
            entity = notificationRepo.save(entity);
        }
        return toResponse(entity);
    }

    @Transactional
    public int markAllRead(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        return notificationRepo.markAllRead(shopId, actorUserId);
    }

    private NotificationResponse toResponse(NotificationEntity entity) {
        Map<String, Object> map = deserializePayload(entity.getPayload());
        String title = stringField(map, "title", entity.getTemplateCode());
        String message = stringField(map, "message", "");
        String targetPath = stringField(map, "targetPath", "");
        boolean unread = !"READ".equalsIgnoreCase(entity.getStatus());

        return new NotificationResponse(
            entity.getId(),
            entity.getShopId(),
            entity.getTemplateCode(),
            title,
            message,
            targetPath,
            entity.getStatus(),
            unread,
            map,
            entity.getCreatedAt()
        );
    }

    private String serializePayload(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload != null ? payload : Collections.emptyMap());
        } catch (Exception ex) {
            return "{}";
        }
    }

    @EventListener
    @Transactional(propagation = Propagation.REQUIRED)
    public void onPlanQuotaExceeded(ShopPlanQuotaExceededEvent event) {
        if (event == null || event.shopId() == null || event.warnings() == null || event.warnings().isEmpty()) {
            return;
        }
        notifyShopStaff(
            event.shopId(),
            "PLAN_QUOTA_EXCEEDED",
            event.shopId(),
            Map.of(
                "title", "Cảnh báo vượt hạn mức gói " + event.planCode(),
                "message", String.join(" ", event.warnings()) + " Các dữ liệu hiện có vẫn giữ nguyên nhưng bạn sẽ không thể tạo thêm cho đến khi giảm số lượng hoặc nâng gói.",
                "planCode", event.planCode()
            )
        );
    }

    private Map<String, Object> deserializePayload(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    private static String stringField(Map<String, Object> map, String key, String fallback) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val) : fallback;
    }

    private static String truncateKey(String raw) {
        if (raw.length() <= 140) {
            return raw;
        }
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception ex) {
            return raw.substring(raw.length() - 140);
        }
    }
}
