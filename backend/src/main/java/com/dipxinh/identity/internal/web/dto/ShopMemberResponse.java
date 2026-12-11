package com.dipxinh.identity.internal.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ShopMemberResponse(
    UUID id,
    UUID shopId,
    UUID userId,
    String email,
    String displayName,
    String roleCode,
    String roleDisplayName,
    String status,
    Instant joinedAt
) {}
