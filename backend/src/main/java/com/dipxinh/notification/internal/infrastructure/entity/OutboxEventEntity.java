package com.dipxinh.notification.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id")
    private UUID shopId;

    @Column(name = "event_type", nullable = false, length = 140)
    private String eventType;

    @Column(name = "aggregate_id")
    private UUID aggregateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected OutboxEventEntity() {
    }

    public OutboxEventEntity(
        UUID shopId,
        String eventType,
        UUID aggregateId,
        String payload,
        Instant now
    ) {
        this.shopId = shopId;
        this.eventType = eventType;
        this.aggregateId = aggregateId;
        this.payload = payload != null ? payload : "{}";
        this.status = "PENDING";
        this.attempts = 0;
        this.createdAt = now;
        this.nextAttemptAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public int getAttempts() {
        return attempts;
    }

    public void markPublished(Instant now) {
        this.status = "PUBLISHED";
        this.publishedAt = now;
    }

    public void markRetryOrFailed(Instant nextAttemptAt, int maxAttempts) {
        this.attempts += 1;
        if (this.attempts >= maxAttempts) {
            this.status = "FAILED";
        } else {
            this.status = "PENDING";
            this.nextAttemptAt = nextAttemptAt;
        }
    }
}
