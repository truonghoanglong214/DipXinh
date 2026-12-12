package com.dipxinh.operations.internal.web.dto;

import java.time.Instant;
import java.util.List;

public record FittingSlotsDayResponse(
    String date,
    int slotMinutes,
    int capacity,
    String timeZone,
    List<FittingSlotItem> slots
) {
    public record FittingSlotItem(
        Instant startsAt,
        Instant endsAt,
        String label,
        int capacity,
        int bookedCount,
        int remainingSeats,
        boolean isPast,
        boolean isAvailable
    ) {}
}
