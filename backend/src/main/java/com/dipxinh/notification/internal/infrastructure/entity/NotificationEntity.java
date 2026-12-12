package com.dipxinh.notification.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class NotificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "shop_id")
    private UUID shopId;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "channel", nullable = false, length = 20)
    private String channel = "IN_APP";

    @Column(name = "template_code", nullable = false, length = 100)
    private String templateCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload = "{}";

    @Column(name = "status", nullable = false, length = 24)
    private String status = "SENT";

    @Column(name = "dedupe_key", nullable = false, length = 140, unique = true)
    private String dedupeKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected NotificationEntity() {}

    public void markRead() {
        this.status = "READ";
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getRecipientUserId() { return recipientUserId; }
    public String getChannel() { return channel; }
    public String getTemplateCode() { return templateCode; }
    public String getPayload() { return payload; }
    public String getStatus() { return status; }
    public String getDedupeKey() { return dedupeKey; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
}
