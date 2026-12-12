package com.dipxinh.operations.internal.infrastructure.repository;

import com.dipxinh.operations.internal.infrastructure.entity.FittingItemEntity;
import com.dipxinh.operations.internal.infrastructure.entity.FittingItemId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SpringDataFittingItemRepository extends JpaRepository<FittingItemEntity, FittingItemId> {

    List<FittingItemEntity> findAllByIdShopIdAndIdAppointmentIdIn(UUID shopId, Collection<UUID> appointmentIds);

    List<FittingItemEntity> findAllByIdShopIdAndIdAppointmentId(UUID shopId, UUID appointmentId);
}
