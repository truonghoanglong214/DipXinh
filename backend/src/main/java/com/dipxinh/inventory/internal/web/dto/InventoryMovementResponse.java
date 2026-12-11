package com.dipxinh.inventory.internal.web.dto;

import java.time.Instant;
import java.util.UUID;

public record InventoryMovementResponse(
    UUID id,
    UUID shopId,
    UUID variantId,
    String movementType,
    Integer quantityDelta,
    String reason,
    UUID actorUserId,
    Instant recordedAt
) {}
