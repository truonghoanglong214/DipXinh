package com.dipxinh.inventory.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rental_order_unit_assignments")
public class RentalOrderUnitAssignmentEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "order_item_id", nullable = false)
    private UUID orderItemId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "rental_unit_id", nullable = false)
    private UUID rentalUnitId;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "assigned_by")
    private UUID assignedBy;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "return_condition", length = 32)
    private String returnCondition;

    @Column(name = "notes")
    private String notes;

    protected RentalOrderUnitAssignmentEntity() {}

    public RentalOrderUnitAssignmentEntity(
        UUID shopId,
        UUID orderId,
        UUID orderItemId,
        UUID variantId,
        UUID rentalUnitId,
        Instant assignedAt,
        UUID assignedBy
    ) {
        this.id = UUID.randomUUID();
        this.shopId = shopId;
        this.orderId = orderId;
        this.orderItemId = orderItemId;
        this.variantId = variantId;
        this.rentalUnitId = rentalUnitId;
        this.assignedAt = assignedAt;
        this.assignedBy = assignedBy;
    }

    public void release(Instant releasedAt, String returnCondition, String notes) {
        this.releasedAt = releasedAt;
        this.returnCondition = returnCondition;
        this.notes = notes;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getOrderId() { return orderId; }
    public UUID getOrderItemId() { return orderItemId; }
    public UUID getVariantId() { return variantId; }
    public UUID getRentalUnitId() { return rentalUnitId; }
    public Instant getAssignedAt() { return assignedAt; }
    public UUID getAssignedBy() { return assignedBy; }
    public Instant getReleasedAt() { return releasedAt; }
    public String getReturnCondition() { return returnCondition; }
    public String getNotes() { return notes; }
}
