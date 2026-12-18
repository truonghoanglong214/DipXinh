package com.dipxinh.inventory.internal.web.dto;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RentalUnitScheduleResponse(
    Instant from,
    Instant to,
    List<UnitScheduleRow> units
) {
    public record UnitScheduleRow(
        UUID unitId,
        UUID variantId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        String unitCode,
        RentalUnitCondition physicalCondition,
        Instant actualReadyAt,
        UUID activeOrderId,
        String activeOrderCode,
        String activeCustomerName,
        Instant activePickupAt,
        Instant activeReturnDueAt,
        List<UnitBusyBlock> busyBlocks
    ) {}

    public record UnitBusyBlock(
        String type,
        Instant startAt,
        Instant endAt,
        UUID orderId,
        String orderCode,
        String customerName
    ) {}
}
