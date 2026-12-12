package com.dipxinh.sales.internal.infrastructure.repository;

import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SpringDataSaleOrderItemRepository extends JpaRepository<SaleOrderItemEntity, UUID> {

    List<SaleOrderItemEntity> findAllByShopIdAndOrderId(UUID shopId, UUID orderId);

    List<SaleOrderItemEntity> findAllByOrderIdIn(Collection<UUID> orderIds);
}
