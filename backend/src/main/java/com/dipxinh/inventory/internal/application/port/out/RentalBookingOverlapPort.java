package com.dipxinh.inventory.internal.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface RentalBookingOverlapPort {

    record BookedInterval(Instant startAt, Instant endAt, int quantity) {}

    record ConfirmedBookingSlot(
        UUID orderId,
        String publicCode,
        Instant startAt,
        Instant endAt,
        int quantity
    ) {}

    List<BookedInterval> findActiveOverlappingBookings(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    );

    List<ConfirmedBookingSlot> findUpcomingConfirmedBookings(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    );
}
