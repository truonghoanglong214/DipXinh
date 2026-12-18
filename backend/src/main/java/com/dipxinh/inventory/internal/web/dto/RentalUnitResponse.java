package com.dipxinh.inventory.internal.web.dto;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;

import java.time.Instant;
import java.util.UUID;

public record RentalUnitResponse(
    UUID id,
    UUID shopId,
    UUID variantId,
    String productTitle,
    String variantSku,
    String sizeLabel,
    String colorLabel,
    String unitCode,
    String qrToken,
    RentalUnitCondition physicalCondition,
    Instant actualReadyAt,
    UUID activeOrderId,
    String activeOrderCode,
    String activeCustomerName,
    Instant activePickupAt,
    Instant activeReturnDueAt
) {}
