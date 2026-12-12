package com.dipxinh.operations.internal.infrastructure.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "fitting_items")
public class FittingItemEntity {

    @EmbeddedId
    private FittingItemId id;

    protected FittingItemEntity() {}

    public FittingItemEntity(UUID shopId, UUID appointmentId, UUID variantId) {
        this.id = new FittingItemId(shopId, appointmentId, variantId);
    }

    public FittingItemId getId() { return id; }
}
