package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.infrastructure.entity.RentalOrderUnitAssignmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataRentalUnitAssignmentRepository extends JpaRepository<RentalOrderUnitAssignmentEntity, UUID> {

    boolean existsByShopIdAndRentalUnitIdAndReleasedAtIsNull(UUID shopId, UUID rentalUnitId);

    Optional<RentalOrderUnitAssignmentEntity> findByShopIdAndRentalUnitIdAndReleasedAtIsNull(UUID shopId, UUID rentalUnitId);

    List<RentalOrderUnitAssignmentEntity> findAllByShopIdAndOrderIdAndReleasedAtIsNull(UUID shopId, UUID orderId);

    List<RentalOrderUnitAssignmentEntity> findAllByShopIdAndOrderIdIn(UUID shopId, Collection<UUID> orderIds);

    List<RentalOrderUnitAssignmentEntity> findAllByShopIdAndReleasedAtIsNull(UUID shopId);

    Optional<RentalOrderUnitAssignmentEntity> findFirstByShopIdAndRentalUnitIdOrderByAssignedAtDesc(
        UUID shopId,
        UUID rentalUnitId
    );
}
