package com.dipxinh.operations.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Public read-only fitting slots query contract exposed by the operations module.
 */
public interface FittingQueryApi {

    record FittingSlotSnapshot(
        Instant startsAt,
        Instant endsAt,
        String label,
        int capacity,
        int bookedCount,
        int remainingSeats,
        boolean isPast,
        boolean isAvailable
    ) {}

    record FittingSlotsDaySnapshot(
        String date,
        int slotMinutes,
        int capacity,
        String timeZone,
        List<FittingSlotSnapshot> slots
    ) {}

    FittingSlotsDaySnapshot getSlotsForShop(UUID shopId, LocalDate date);
}
