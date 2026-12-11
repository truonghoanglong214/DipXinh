package com.dipxinh.identity.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Public read-only shop lookup & quota contract exposed by the identity module.
 */
public interface ShopDirectory {

    record PublicShopInfo(
        UUID id,
        String slug,
        String name,
        boolean storeEnabled,
        int postReturnBufferHours
    ) {}

    Optional<PublicShopInfo> findActiveStorefrontBySlug(String slug);

    Optional<Integer> findProductLimit(UUID shopId);
}
