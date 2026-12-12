package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.infrastructure.entity.ShopInvitationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataShopInvitationRepository extends JpaRepository<ShopInvitationEntity, UUID> {

    Optional<ShopInvitationEntity> findByTokenHash(String tokenHash);

    List<ShopInvitationEntity> findAllByShopIdOrderByCreatedAtDesc(UUID shopId);

    @Query("""
        SELECT COUNT(i) > 0 FROM ShopInvitationEntity i
        WHERE i.shopId = :shopId
          AND LOWER(i.email) = LOWER(:email)
          AND i.status = 'PENDING'
          AND i.expiresAt > :now
        """)
    boolean existsPendingActiveByShopIdAndEmail(
        @Param("shopId") UUID shopId,
        @Param("email") String email,
        @Param("now") Instant now
    );

    @Query("""
        SELECT COUNT(i) FROM ShopInvitationEntity i
        WHERE i.shopId = :shopId
          AND i.status = 'PENDING'
          AND i.expiresAt > :now
        """)
    long countPendingActiveByShopId(
        @Param("shopId") UUID shopId,
        @Param("now") Instant now
    );
}
