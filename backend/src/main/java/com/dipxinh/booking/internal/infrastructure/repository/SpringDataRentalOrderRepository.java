package com.dipxinh.booking.internal.infrastructure.repository;

import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataRentalOrderRepository extends JpaRepository<RentalOrderEntity, UUID> {

    Optional<RentalOrderEntity> findByShopIdAndId(UUID shopId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RentalOrderEntity o WHERE o.shopId = :shopId AND o.id = :id")
    Optional<RentalOrderEntity> findForUpdateByShopIdAndId(@Param("shopId") UUID shopId, @Param("id") UUID id);

    @Modifying
    @Query("""
        UPDATE RentalOrderEntity o
        SET o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.EXPIRED,
            o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.RELEASED,
            o.blockEndAt = :now
        WHERE o.shopId = :shopId
          AND o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.PENDING_PAYMENT
          AND o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_TRANSFER
          AND o.holdExpiresAt IS NOT NULL
          AND o.holdExpiresAt <= :now
        """)
    int expireStaleHolds(@Param("shopId") UUID shopId, @Param("now") Instant now);

    List<RentalOrderEntity> findAllByShopIdOrderByCreatedAtDesc(UUID shopId);

    List<RentalOrderEntity> findAllByShopIdAndStatusOrderByCreatedAtDesc(UUID shopId, RentalOrderStatus status);

    List<RentalOrderEntity> findAllByCustomerIdInOrderByCreatedAtDesc(List<UUID> customerIds);
}
