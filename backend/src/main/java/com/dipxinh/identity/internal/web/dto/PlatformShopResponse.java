package com.dipxinh.identity.internal.web.dto;

import com.dipxinh.identity.internal.domain.ShopStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PlatformShopResponse(
    UUID id,
    String slug,
    String name,
    ShopStatus status,
    UUID ownerUserId,
    String ownerEmail,
    String ownerDisplayName,
    String planCode,
    String subscriptionStatus,
    Instant subscriptionEndsAt,
    long staffUsed,
    int staffLimit,
    long productUsed,
    int productLimit,
    Instant createdAt,
    List<String> quotaWarnings
) {}
