package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalUnitEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataRentalUnitRepository extends JpaRepository<RentalUnitEntity, UUID> {

    List<RentalUnitEntity> findAllByShopIdAndRetiredFalseOrderByUnitCodeAsc(UUID shopId);

    List<RentalUnitEntity> findAllByShopIdAndVariantIdAndRetiredFalseOrderByUnitCodeAsc(UUID shopId, UUID variantId);

    List<RentalUnitEntity> findAllByShopIdAndVariantIdAndRetiredFalseAndPhysicalConditionOrderByUnitCodeAsc(
        UUID shopId,
        UUID variantId,
        RentalUnitCondition physicalCondition
    );

    Optional<RentalUnitEntity> findByShopIdAndIdAndRetiredFalse(UUID shopId, UUID id);

    boolean existsByShopIdAndUnitCode(UUID shopId, String unitCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT u FROM RentalUnitEntity u
        WHERE u.shopId = :shopId AND u.id = :unitId AND u.retired = false
        """)
    Optional<RentalUnitEntity> findActiveForUpdate(@Param("shopId") UUID shopId, @Param("unitId") UUID unitId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT u FROM RentalUnitEntity u
        WHERE u.shopId = :shopId AND u.id IN :unitIds AND u.retired = false
        ORDER BY u.unitCode ASC
        """)
    List<RentalUnitEntity> findAllActiveByIdsForUpdate(
        @Param("shopId") UUID shopId,
        @Param("unitIds") Collection<UUID> unitIds
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT u FROM RentalUnitEntity u
        WHERE u.shopId = :shopId AND u.variantId = :variantId AND u.retired = false
        ORDER BY u.unitCode ASC
        """)
    List<RentalUnitEntity> findAllActiveByVariantForUpdate(
        @Param("shopId") UUID shopId,
        @Param("variantId") UUID variantId
    );
}
