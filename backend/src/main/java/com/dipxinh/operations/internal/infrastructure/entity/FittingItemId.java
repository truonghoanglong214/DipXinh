package com.dipxinh.operations.internal.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class FittingItemId implements Serializable {

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "appointment_id", nullable = false)
    private UUID appointmentId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    protected FittingItemId() {}

    public FittingItemId(UUID shopId, UUID appointmentId, UUID variantId) {
        this.shopId = shopId;
        this.appointmentId = appointmentId;
        this.variantId = variantId;
    }

    public UUID getShopId() { return shopId; }
    public UUID getAppointmentId() { return appointmentId; }
    public UUID getVariantId() { return variantId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FittingItemId that)) return false;
        return Objects.equals(shopId, that.shopId)
            && Objects.equals(appointmentId, that.appointmentId)
            && Objects.equals(variantId, that.variantId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(shopId, appointmentId, variantId);
    }
}
