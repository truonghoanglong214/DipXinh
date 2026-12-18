package com.dipxinh.inventory.internal.infrastructure.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "rental_stock")
public class RentalStockEntity {

    @EmbeddedId
    private RentalStockId id;

    @Column(name = "quantity_total", nullable = false)
    private int quantityTotal = 0;

    @Column(name = "quantity_maintenance", nullable = false)
    private int quantityMaintenance = 0;

    @Version
    @Column(name = "version", nullable = false)
    private long version = 0L;

    protected RentalStockEntity() {}

    public RentalStockEntity(RentalStockId id, int quantityTotal, int quantityMaintenance) {
        this.id = id;
        this.quantityTotal = Math.max(0, quantityTotal);
        this.quantityMaintenance = Math.max(0, quantityMaintenance);
        this.version = 0L;
    }

    public void adjust(int totalDelta, int maintenanceDelta) {
        int newTotal = this.quantityTotal + totalDelta;
        int newMaintenance = this.quantityMaintenance + maintenanceDelta;
        if (newTotal < 0) {
            throw new IllegalArgumentException("Tổng số lượng đồ thuê không được nhỏ hơn 0");
        }
        if (newMaintenance < 0) {
            throw new IllegalArgumentException("Số lượng đang bảo trì không được nhỏ hơn 0");
        }
        if (newMaintenance > newTotal) {
            throw new IllegalArgumentException("Số lượng đang bảo trì không được vượt quá tổng số lượng đồ thuê");
        }
        this.quantityTotal = newTotal;
        this.quantityMaintenance = newMaintenance;
    }

    public void syncCounts(int total, int maintenance) {
        if (total < 0 || maintenance < 0 || maintenance > total) {
            throw new IllegalArgumentException("Số liệu đồng bộ tồn kho thuê không hợp lệ");
        }
        this.quantityTotal = total;
        this.quantityMaintenance = maintenance;
    }

    public RentalStockId getId() { return id; }
    public int getQuantityTotal() { return quantityTotal; }
    public int getQuantityMaintenance() { return quantityMaintenance; }
    public long getVersion() { return version; }
}
