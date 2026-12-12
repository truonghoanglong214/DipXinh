package com.dipxinh.identity.internal.application.port.out;

import com.dipxinh.identity.internal.domain.ShopInvitation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopInvitationRepository {
    ShopInvitation save(ShopInvitation invitation);
    Optional<ShopInvitation> findById(UUID id);
    Optional<ShopInvitation> findByTokenHash(String tokenHash);
    List<ShopInvitation> findAllByShopIdOrderByCreatedAtDesc(UUID shopId);
    boolean existsPendingByShopIdAndEmail(UUID shopId, String email, Instant now);
    long countPendingActiveByShopId(UUID shopId, Instant now);
}
