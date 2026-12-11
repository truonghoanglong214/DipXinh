package com.dipxinh.identity.internal.application.port.out;

import com.dipxinh.identity.internal.domain.ShopMembership;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopMembershipRepository {
    ShopMembership save(ShopMembership membership);
    Optional<ShopMembership> findById(UUID id);
    List<ShopMembership> findAllByUserIdAndStatus(UUID userId, String status);
    List<ShopMembership> findAllByShopId(UUID shopId);
    Optional<ShopMembership> findByShopIdAndUserId(UUID shopId, UUID userId);
    long countByShopIdAndStatus(UUID shopId, String status);
}
