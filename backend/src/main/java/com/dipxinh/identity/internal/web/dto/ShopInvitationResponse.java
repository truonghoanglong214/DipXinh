package com.dipxinh.identity.internal.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ShopInvitationResponse(
    UUID id,
    UUID shopId,
    String email,
    String roleCode,
    String status,
    Instant expiresAt,
    Instant acceptedAt,
    Instant createdAt,
    String inviteToken
) {}
