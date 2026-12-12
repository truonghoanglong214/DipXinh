package com.dipxinh.sales.internal.infrastructure.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class SaleIdempotencyKeyId implements Serializable {

    private UUID shopId;
    private String operation;
    private String idempotencyKey;

    public SaleIdempotencyKeyId() {}

    public SaleIdempotencyKeyId(UUID shopId, String operation, String idempotencyKey) {
        this.shopId = shopId;
        this.operation = operation;
        this.idempotencyKey = idempotencyKey;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SaleIdempotencyKeyId that)) return false;
        return Objects.equals(shopId, that.shopId)
            && Objects.equals(operation, that.operation)
            && Objects.equals(idempotencyKey, that.idempotencyKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(shopId, operation, idempotencyKey);
    }
}
