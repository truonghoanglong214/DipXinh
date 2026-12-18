package com.dipxinh.booking.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_idempotency_keys")
public class OrderIdempotencyKeyEntity {

    @EmbeddedId
    private OrderIdempotencyKeyId id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "target_order_id")
    private UUID targetOrderId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected OrderIdempotencyKeyEntity() {}

    public OrderIdempotencyKeyEntity(
        UUID shopId,
        String operation,
        String idempotencyKey,
        UUID orderId,
        UUID actorUserId,
        UUID targetOrderId,
        Instant createdAt
    ) {
        this.id = new OrderIdempotencyKeyId(shopId, operation, idempotencyKey);
        this.orderId = orderId;
        this.actorUserId = actorUserId;
        this.targetOrderId = targetOrderId;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public OrderIdempotencyKeyId getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public UUID getActorUserId() { return actorUserId; }
    public UUID getTargetOrderId() { return targetOrderId; }
    public Instant getCreatedAt() { return createdAt; }
}
