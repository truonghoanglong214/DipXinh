package com.dipxinh.booking.internal.infrastructure.repository;

import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataRentalOrderItemRepository extends JpaRepository<RentalOrderItemEntity, UUID> {

    List<RentalOrderItemEntity> findAllByShopIdAndOrderId(UUID shopId, UUID orderId);

    List<RentalOrderItemEntity> findAllByOrderIdIn(List<UUID> orderIds);
}
