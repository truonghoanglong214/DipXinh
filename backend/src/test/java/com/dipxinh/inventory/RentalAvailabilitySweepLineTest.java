package com.dipxinh.inventory;

import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort.BookedInterval;
import com.dipxinh.inventory.internal.application.service.RentalAvailabilityService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RentalAvailabilitySweepLineTest {

    @Test
    void shouldReturnZeroForEmptyIntervals() {
        Instant start = Instant.parse("2026-12-25T08:00:00Z");
        Instant end = Instant.parse("2026-12-28T08:00:00Z");
        assertEquals(0, RentalAvailabilityService.computePeakConcurrency(List.of(), start, end));
    }

    @Test
    void shouldNotDoubleCountBackToBackHalfOpenIntervals() {
        Instant t1 = Instant.parse("2026-12-25T08:00:00Z");
        Instant t2 = Instant.parse("2026-12-26T08:00:00Z");
        Instant t3 = Instant.parse("2026-12-27T08:00:00Z");

        // [t1, t2) followed immediately by [t2, t3) => peak concurrency must be 1, not 2
        int peak = RentalAvailabilityService.computePeakConcurrency(
            List.of(new BookedInterval(t1, t2, 1), new BookedInterval(t2, t3, 1)),
            t1,
            t3
        );
        assertEquals(1, peak);
    }

    @Test
    void shouldComputePeakAcrossOverlappingBookings() {
        Instant wStart = Instant.parse("2026-12-25T00:00:00Z");
        Instant wEnd = Instant.parse("2026-12-30T00:00:00Z");

        List<BookedInterval> intervals = List.of(
            new BookedInterval(Instant.parse("2026-12-24T00:00:00Z"), Instant.parse("2026-12-27T00:00:00Z"), 2),
            new BookedInterval(Instant.parse("2026-12-26T00:00:00Z"), Instant.parse("2026-12-29T00:00:00Z"), 3),
            new BookedInterval(Instant.parse("2026-12-27T00:00:00Z"), Instant.parse("2026-12-31T00:00:00Z"), 1)
        );
        // Dec 26..27 overlaps interval 1 (2) + interval 2 (3) = 5 (interval 3 starts exactly at Dec 27)
        assertEquals(5, RentalAvailabilityService.computePeakConcurrency(intervals, wStart, wEnd));
    }
}
