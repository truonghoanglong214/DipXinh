package com.dipxinh.identity.internal.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ShopProvisioningPort {

    record ShopQuotaInfo(
        String planCode,
        String planName,
        String status,
        Instant startsAt,
        Instant endsAt,
        int staffLimit,
        int productLimit,
        long staffUsed,
        long productUsed
    ) {}

    void initializeDefaultFittingAndSubscription(UUID shopId, Instant now);

    Optional<ShopQuotaInfo> findShopQuota(UUID shopId);
}
