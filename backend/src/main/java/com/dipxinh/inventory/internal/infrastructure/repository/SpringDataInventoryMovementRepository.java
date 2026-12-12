package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.infrastructure.entity.InventoryMovementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataInventoryMovementRepository extends JpaRepository<InventoryMovementEntity, UUID> {
    List<InventoryMovementEntity> findTop100ByShopIdOrderByRecordedAtDesc(UUID shopId);
    List<InventoryMovementEntity> findTop100ByShopIdAndVariantIdOrderByRecordedAtDesc(UUID shopId, UUID variantId);
}
