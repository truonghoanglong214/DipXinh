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

    Optional<RentalOrderEntity> findByShopIdAndPublicCodeIgnoreCase(UUID shopId, String publicCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RentalOrderEntity o WHERE o.id = :id")
    Optional<RentalOrderEntity> findForUpdateById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RentalOrderEntity o WHERE o.shopId = :shopId AND o.id = :id")
    Optional<RentalOrderEntity> findForUpdateByShopIdAndId(@Param("shopId") UUID shopId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RentalOrderEntity o WHERE o.shopId = :shopId AND UPPER(o.publicCode) = UPPER(:publicCode)")
    Optional<RentalOrderEntity> findForUpdateByShopIdAndPublicCodeIgnoreCase(
        @Param("shopId") UUID shopId,
        @Param("publicCode") String publicCode
    );

    @Query("""
        SELECT COUNT(o)
        FROM RentalOrderEntity o
        JOIN CustomerProfileEntity c
          ON c.shopId = o.shopId AND c.id = o.customerId
        WHERE o.shopId = :shopId
          AND c.normalizedPhone = :normalizedPhone
          AND o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.PENDING_PAYMENT
          AND (
            (o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_VERIFICATION
                AND (o.verificationExpiresAt IS NULL OR o.verificationExpiresAt > :now))
            OR (o.holdExpiresAt IS NOT NULL AND o.holdExpiresAt > :now)
          )
        """)
    long countActivePendingByShopIdAndNormalizedPhone(
        @Param("shopId") UUID shopId,
        @Param("normalizedPhone") String normalizedPhone,
        @Param("now") Instant now
    );

    @Modifying
    @Query("""
        UPDATE RentalOrderEntity o
        SET o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.EXPIRED,
            o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.RELEASED,
            o.blockEndAt = :now,
            o.version = o.version + 1
        WHERE o.shopId = :shopId
          AND o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.PENDING_PAYMENT
          AND (
            (o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_TRANSFER
                AND o.holdExpiresAt IS NOT NULL
                AND o.holdExpiresAt <= :now)
            OR (o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_VERIFICATION
                AND o.verificationExpiresAt IS NOT NULL
                AND o.verificationExpiresAt <= :now)
          )
        """)
    int expireStaleHolds(@Param("shopId") UUID shopId, @Param("now") Instant now);

    @Modifying
    @Query("""
        UPDATE RentalOrderEntity o
        SET o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.EXPIRED,
            o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.RELEASED,
            o.blockEndAt = :now,
            o.version = o.version + 1
        WHERE o.status = com.dipxinh.booking.internal.domain.RentalOrderStatus.PENDING_PAYMENT
          AND (
            (o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_TRANSFER
                AND o.holdExpiresAt IS NOT NULL
                AND o.holdExpiresAt <= :now)
            OR (o.holdStage = com.dipxinh.booking.internal.domain.RentalHoldStage.AWAITING_VERIFICATION
                AND o.verificationExpiresAt IS NOT NULL
                AND o.verificationExpiresAt <= :now)
          )
        """)
    int expireAllStaleHolds(@Param("now") Instant now);

    List<RentalOrderEntity> findAllByShopIdOrderByCreatedAtDesc(UUID shopId);

    List<RentalOrderEntity> findAllByShopIdAndStatusOrderByCreatedAtDesc(UUID shopId, RentalOrderStatus status);

    List<RentalOrderEntity> findAllByCustomerIdInOrderByCreatedAtDesc(List<UUID> customerIds);
}
