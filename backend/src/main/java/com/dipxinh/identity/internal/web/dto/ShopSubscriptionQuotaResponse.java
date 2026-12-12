package com.dipxinh.identity.internal.web.dto;

import java.time.Instant;

public record ShopSubscriptionQuotaResponse(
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
