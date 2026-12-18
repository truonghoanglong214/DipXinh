package com.dipxinh.sales.internal.infrastructure.repository;

import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataSaleOrderRepository extends JpaRepository<SaleOrderEntity, UUID> {

    Optional<SaleOrderEntity> findByShopIdAndId(UUID shopId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM SaleOrderEntity o WHERE o.shopId = :shopId AND o.id = :id")
    Optional<SaleOrderEntity> findForUpdateByShopIdAndId(@Param("shopId") UUID shopId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM SaleOrderEntity o WHERE o.id = :id")
    Optional<SaleOrderEntity> findForUpdateById(@Param("id") UUID id);

    List<SaleOrderEntity> findAllByShopIdOrderByCreatedAtDesc(UUID shopId);

    List<SaleOrderEntity> findAllByShopIdAndStatusOrderByCreatedAtDesc(UUID shopId, SaleOrderStatus status);

    List<SaleOrderEntity> findAllByCustomerIdInOrderByCreatedAtDesc(Collection<UUID> customerIds);

    @Query("""
        SELECT o.id FROM SaleOrderEntity o
        WHERE o.status = 'PENDING_PAYMENT'
          AND o.holdExpiresAt IS NOT NULL
          AND o.holdExpiresAt <= :now
          AND o.transferReportedAt IS NULL
        """)
    List<UUID> findExpiredHoldOrderIds(@Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o FROM SaleOrderEntity o
        WHERE o.shopId = :shopId
          AND o.status = 'PENDING_PAYMENT'
          AND o.holdExpiresAt IS NOT NULL
          AND o.holdExpiresAt <= :now
          AND o.transferReportedAt IS NULL
        ORDER BY o.id ASC
        """)
    List<SaleOrderEntity> findExpiredHoldsForUpdateByShopId(@Param("shopId") UUID shopId, @Param("now") Instant now);
}
