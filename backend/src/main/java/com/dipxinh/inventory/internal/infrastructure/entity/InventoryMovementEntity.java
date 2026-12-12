package com.dipxinh.inventory.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_movements")
public class InventoryMovementEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "rental_unit_id")
    private UUID rentalUnitId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "movement_type", nullable = false, length = 48)
    private String movementType;

    @Column(name = "quantity_delta")
    private Integer quantityDelta;

    @Column(name = "reason", columnDefinition = "text")
    private String reason;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected InventoryMovementEntity() {}

    public InventoryMovementEntity(
        UUID shopId,
        UUID variantId,
        String movementType,
        Integer quantityDelta,
        String reason,
        UUID actorUserId,
        Instant recordedAt
    ) {
        this.shopId = shopId;
        this.variantId = variantId;
        this.movementType = movementType;
        this.quantityDelta = quantityDelta;
        this.reason = reason;
        this.actorUserId = actorUserId;
        this.recordedAt = recordedAt != null ? recordedAt : Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getRentalUnitId() { return rentalUnitId; }
    public UUID getVariantId() { return variantId; }
    public String getMovementType() { return movementType; }
    public Integer getQuantityDelta() { return quantityDelta; }
    public String getReason() { return reason; }
    public UUID getActorUserId() { return actorUserId; }
    public Instant getRecordedAt() { return recordedAt; }
}
