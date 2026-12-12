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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected OrderIdempotencyKeyEntity() {}

    public OrderIdempotencyKeyEntity(UUID shopId, String operation, String idempotencyKey, UUID orderId, Instant createdAt) {
        this.id = new OrderIdempotencyKeyId(shopId, operation, idempotencyKey);
        this.orderId = orderId;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public OrderIdempotencyKeyId getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public Instant getCreatedAt() { return createdAt; }
}
