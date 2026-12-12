package com.dipxinh.identity.internal.domain;

import java.time.Instant;
import java.util.UUID;

public record ShopMembership(
    UUID id,
    UUID shopId,
    UUID userId,
    UUID roleId,
    String status,
    Instant joinedAt
) {
    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
