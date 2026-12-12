package com.dipxinh.notification.internal.infrastructure.repository;

import com.dipxinh.notification.internal.infrastructure.entity.NotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataNotificationRepository extends JpaRepository<NotificationEntity, UUID> {

    List<NotificationEntity> findTop50ByShopIdAndRecipientUserIdAndChannelOrderByCreatedAtDesc(
        UUID shopId,
        UUID recipientUserId,
        String channel
    );

    long countByShopIdAndRecipientUserIdAndChannelAndStatus(
        UUID shopId,
        UUID recipientUserId,
        String channel,
        String status
    );

    Optional<NotificationEntity> findByIdAndShopIdAndRecipientUserId(
        UUID id,
        UUID shopId,
        UUID recipientUserId
    );

    @Modifying
    @Query(value = """
        INSERT INTO notifications (
            id, shop_id, recipient_user_id, channel, template_code, payload, status, dedupe_key, created_at, sent_at
        )
        VALUES (
            :id, :shopId, :recipientUserId, 'IN_APP', :templateCode, CAST(:payload AS jsonb), 'SENT', :dedupeKey, :now, :now
        )
        ON CONFLICT (dedupe_key) DO NOTHING
        """, nativeQuery = true)
    void insertInAppIgnoreConflict(
        @Param("id") UUID id,
        @Param("shopId") UUID shopId,
        @Param("recipientUserId") UUID recipientUserId,
        @Param("templateCode") String templateCode,
        @Param("payload") String payload,
        @Param("dedupeKey") String dedupeKey,
        @Param("now") Instant now
    );

    @Modifying
    @Query("""
        UPDATE NotificationEntity n
        SET n.status = 'READ'
        WHERE n.shopId = :shopId
          AND n.recipientUserId = :recipientUserId
          AND n.channel = 'IN_APP'
          AND n.status <> 'READ'
        """)
    int markAllRead(
        @Param("shopId") UUID shopId,
        @Param("recipientUserId") UUID recipientUserId
    );
}
