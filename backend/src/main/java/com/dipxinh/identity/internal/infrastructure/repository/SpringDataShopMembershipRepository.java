package com.dipxinh.identity.internal.infrastructure.repository;

import
    com.dipxinh.identity.internal.infrastructure.entity.ShopMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataShopMembershipRepository extends
    JpaRepository<ShopMembershipEntity, UUID> {
    List<ShopMembershipEntity> findAllByUserIdAndStatus(UUID userId, String
        status);
    List<ShopMembershipEntity> findAllByShopId(UUID shopId);
    Optional<ShopMembershipEntity> findByShopIdAndUserId(UUID shopId, UUID
        userId);
    long countByShopIdAndStatus(UUID shopId, String status);
}
