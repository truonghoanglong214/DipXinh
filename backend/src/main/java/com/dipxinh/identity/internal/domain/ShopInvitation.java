package com.dipxinh.identity.internal.domain;

import java.time.Instant;
import java.util.UUID;

public record ShopInvitation(
    UUID id,
    UUID shopId,
    String email,
    String roleCode,
    String tokenHash,
    String status,
    UUID invitedBy,
    Instant expiresAt,
    Instant acceptedAt,
    Instant createdAt
) {
    public boolean isPending() {
        return "PENDING".equals(status);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
