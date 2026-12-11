package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataRentalStockRepository extends JpaRepository<RentalStockEntity, RentalStockId> {

    List<RentalStockEntity> findAllByIdShopId(UUID shopId);

    @Modifying
    @Query(value = """
        INSERT INTO rental_stock (shop_id, variant_id, quantity_total, quantity_maintenance, version)
        VALUES (:shopId, :variantId, 0, 0, 0)
        ON CONFLICT (shop_id, variant_id) DO NOTHING
        """, nativeQuery = true)
    void ensureRowExists(@Param("shopId") UUID shopId, @Param("variantId") UUID variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RentalStockEntity r WHERE r.id.shopId = :shopId AND r.id.variantId = :variantId")
    Optional<RentalStockEntity> findForUpdate(@Param("shopId") UUID shopId, @Param("variantId") UUID variantId);
}
