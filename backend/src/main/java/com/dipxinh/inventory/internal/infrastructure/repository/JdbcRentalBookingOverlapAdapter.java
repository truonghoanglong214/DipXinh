package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcRentalBookingOverlapAdapter implements RentalBookingOverlapPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcRentalBookingOverlapAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<BookedInterval> findActiveOverlappingBookings(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    ) {
        return jdbcTemplate.query(
            """
            SELECT
                ro.pickup_at AS start_at,
                (ro.return_due_at + make_interval(hours => ?)) AS end_at,
                roi.quantity
            FROM rental_order_items roi
            JOIN rental_orders ro
              ON ro.shop_id = roi.shop_id AND ro.id = roi.order_id
            WHERE roi.shop_id = ?
              AND roi.variant_id = ?
              AND ro.status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
              AND ro.pickup_at < ?
              AND (ro.return_due_at + make_interval(hours => ?)) > ?
            """,
            (rs, rowNum) -> new BookedInterval(
                rs.getTimestamp("start_at").toInstant(),
                rs.getTimestamp("end_at").toInstant(),
                rs.getInt("quantity")
            ),
            defaultBufferHours,
            shopId,
            variantId,
            Timestamp.from(windowEnd),
            defaultBufferHours,
            Timestamp.from(windowStart)
        );
    }
}
