package com.dipxinh.sales.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sale_idempotency_keys")
@IdClass(SaleIdempotencyKeyId.class)
public class SaleIdempotencyKeyEntity {

    @Id
    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Id
    @Column(name = "operation", nullable = false, length = 40)
    private String operation;

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "target_order_id")
    private UUID targetOrderId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SaleIdempotencyKeyEntity() {}

    public SaleIdempotencyKeyEntity(
        UUID shopId,
        String operation,
        String idempotencyKey,
        UUID orderId,
        UUID actorUserId,
        UUID targetOrderId,
        Instant createdAt
    ) {
        this.shopId = shopId;
        this.operation = operation;
        this.idempotencyKey = idempotencyKey;
        this.orderId = orderId;
        this.actorUserId = actorUserId;
        this.targetOrderId = targetOrderId;
        this.createdAt = createdAt;
    }

    public UUID getShopId() { return shopId; }
    public String getOperation() { return operation; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public UUID getOrderId() { return orderId; }
    public UUID getActorUserId() { return actorUserId; }
    public UUID getTargetOrderId() { return targetOrderId; }
    public Instant getCreatedAt() { return createdAt; }
}
