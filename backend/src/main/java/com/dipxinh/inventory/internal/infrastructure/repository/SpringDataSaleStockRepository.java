package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.infrastructure.entity.SaleStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.SaleStockId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataSaleStockRepository extends JpaRepository<SaleStockEntity, SaleStockId> {

    List<SaleStockEntity> findAllByIdShopId(UUID shopId);

    @Modifying
    @Query(value = """
        INSERT INTO sale_stock (shop_id, variant_id, quantity_on_hand, quantity_reserved, version)
        VALUES (:shopId, :variantId, 0, 0, 0)
        ON CONFLICT (shop_id, variant_id) DO NOTHING
        """, nativeQuery = true)
    void ensureRowExists(@Param("shopId") UUID shopId, @Param("variantId") UUID variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SaleStockEntity s WHERE s.id.shopId = :shopId AND s.id.variantId = :variantId")
    Optional<SaleStockEntity> findForUpdate(@Param("shopId") UUID shopId, @Param("variantId") UUID variantId);
}
