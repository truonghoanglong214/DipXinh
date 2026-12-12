package com.dipxinh.booking.internal.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class OrderIdempotencyKeyId implements Serializable {

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "operation", nullable = false, length = 40)
    private String operation;

    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    protected OrderIdempotencyKeyId() {}

    public OrderIdempotencyKeyId(UUID shopId, String operation, String idempotencyKey) {
        this.shopId = shopId;
        this.operation = operation;
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getShopId() { return shopId; }
    public String getOperation() { return operation; }
    public String getIdempotencyKey() { return idempotencyKey; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof OrderIdempotencyKeyId that)) return false;
        return Objects.equals(shopId, that.shopId)
            && Objects.equals(operation, that.operation)
            && Objects.equals(idempotencyKey, that.idempotencyKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(shopId, operation, idempotencyKey);
    }
}
