package com.dipxinh.inventory.internal.domain;

import java.time.Instant;
import java.util.UUID;

public record InventoryMovement(
    UUID id,
    UUID shopId,
    UUID variantId,
    String movementType,
    Integer quantityDelta,
    String reason,
    UUID actorUserId,
    Instant recordedAt
) {}
