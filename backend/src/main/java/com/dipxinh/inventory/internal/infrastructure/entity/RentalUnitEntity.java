package com.dipxinh.inventory.internal.infrastructure.entity;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rental_units")
public class RentalUnitEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "qr_token", nullable = false, length = 120)
    private String qrToken;

    @Column(name = "unit_code", nullable = false, length = 90)
    private String unitCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "physical_condition", nullable = false, length = 32)
    private RentalUnitCondition physicalCondition = RentalUnitCondition.READY;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "current_measurements", nullable = false, columnDefinition = "jsonb")
    private String currentMeasurements = "{}";

    @Column(name = "actual_ready_at")
    private Instant actualReadyAt;

    @Column(name = "is_retired", nullable = false)
    private boolean retired = false;

    @Version
    @Column(name = "version", nullable = false)
    private long version = 0L;

    protected RentalUnitEntity() {}

    public RentalUnitEntity(
        UUID shopId,
        UUID variantId,
        String qrToken,
        String unitCode,
        RentalUnitCondition physicalCondition
    ) {
        this.id = UUID.randomUUID();
        this.shopId = shopId;
        this.variantId = variantId;
        this.qrToken = qrToken;
        this.unitCode = unitCode;
        this.physicalCondition = physicalCondition != null ? physicalCondition : RentalUnitCondition.READY;
        this.currentMeasurements = "{}";
        this.retired = false;
        this.version = 0L;
    }

    public void updateCondition(RentalUnitCondition condition, Instant actualReadyAt) {
        this.physicalCondition = condition;
        this.actualReadyAt = actualReadyAt;
    }

    public void retire() {
        this.retired = true;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getVariantId() { return variantId; }
    public String getQrToken() { return qrToken; }
    public String getUnitCode() { return unitCode; }
    public RentalUnitCondition getPhysicalCondition() { return physicalCondition; }
    public String getCurrentMeasurements() { return currentMeasurements; }
    public Instant getActualReadyAt() { return actualReadyAt; }
    public boolean isRetired() { return retired; }
    public long getVersion() { return version; }
}
