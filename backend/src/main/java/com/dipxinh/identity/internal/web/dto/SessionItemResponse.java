package com.dipxinh.identity.internal.web.dto;

import java.time.Instant;
import java.util.UUID;

public record SessionItemResponse(
    UUID id,
    String clientLabel,
    Instant createdAt,
    Instant lastUsedAt,
    Instant absoluteExpiresAt,
    boolean isCurrent
) {
}
