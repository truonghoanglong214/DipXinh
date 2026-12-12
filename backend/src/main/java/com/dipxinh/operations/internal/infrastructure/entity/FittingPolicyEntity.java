package com.dipxinh.operations.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(name = "fitting_policies")
public class FittingPolicyEntity {

    @Id
    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "slot_minutes", nullable = false)
    private int slotMinutes = 30;

    @Column(name = "capacity", nullable = false)
    private int capacity = 2;

    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "schedule_rules", nullable = false, columnDefinition = "jsonb")
    private String scheduleRules = "{}";

    protected FittingPolicyEntity() {}

    public FittingPolicyEntity(UUID shopId, int slotMinutes, int capacity, int bufferMinutes) {
        this.shopId = shopId;
        this.slotMinutes = slotMinutes;
        this.capacity = capacity;
        this.bufferMinutes = bufferMinutes;
        this.scheduleRules = "{}";
    }

    public void update(int slotMinutes, int capacity, int bufferMinutes) {
        this.slotMinutes = slotMinutes;
        this.capacity = capacity;
        this.bufferMinutes = bufferMinutes;
    }

    public UUID getShopId() { return shopId; }
    public int getSlotMinutes() { return slotMinutes; }
    public int getCapacity() { return capacity; }
    public int getBufferMinutes() { return bufferMinutes; }
    public String getScheduleRules() { return scheduleRules; }
}
