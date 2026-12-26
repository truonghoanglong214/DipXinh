package com.dipxinh.inventory.internal.infrastructure.repository;

import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcRentalBookingOverlapAdapter implements RentalBookingOverlapPort {

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public JdbcRentalBookingOverlapAdapter(JdbcTemplate jdbcTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public List<BookedInterval> findActiveOverlappingBookings(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    ) {
        Instant now = Instant.now(clock);
        Timestamp nowTs = Timestamp.from(now);
        Timestamp nowPlusBufferTs = Timestamp.from(now.plus(defaultBufferHours, ChronoUnit.HOURS));
        return jdbcTemplate.query(
            """
            SELECT
                ro.pickup_at AS start_at,
                CASE
                    WHEN ro.status = 'IN_PROGRESS' AND ro.return_due_at < ?
                        THEN GREATEST(COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?)), CAST(? AS timestamptz))
                    ELSE COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?))
                END AS end_at,
                roi.quantity
            FROM rental_order_items roi
            JOIN rental_orders ro
              ON ro.shop_id = roi.shop_id AND ro.id = roi.order_id
            WHERE roi.shop_id = ?
              AND roi.variant_id = ?
              AND (
                    ro.status IN ('CONFIRMED', 'IN_PROGRESS')
                    OR (
                        ro.status = 'PENDING_PAYMENT'
                        AND (
                            (ro.hold_stage = 'AWAITING_VERIFICATION' AND (ro.verification_expires_at IS NULL OR ro.verification_expires_at > ?))
                            OR (ro.hold_stage = 'AWAITING_TRANSFER' AND ro.hold_expires_at > ?)
                        )
                    )
                    OR (
                        ro.status = 'COMPLETED'
                        AND ro.block_end_at IS NOT NULL
                        AND ro.block_end_at > ?
                        AND ro.block_end_at > ro.pickup_at
                    )
              )
              AND ro.pickup_at < ?
              AND (
                    CASE
                        WHEN ro.status = 'IN_PROGRESS' AND ro.return_due_at < ?
                            THEN GREATEST(COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?)), CAST(? AS timestamptz))
                        ELSE COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?))
                    END
              ) > ?
            """,
            (rs, rowNum) -> new BookedInterval(
                rs.getTimestamp("start_at").toInstant(),
                rs.getTimestamp("end_at").toInstant(),
                rs.getInt("quantity")
            ),
            nowTs,
            defaultBufferHours,
            nowPlusBufferTs,
            defaultBufferHours,
            shopId,
            variantId,
            nowTs,
            nowTs,
            nowTs,
            Timestamp.from(windowEnd),
            nowTs,
            defaultBufferHours,
            nowPlusBufferTs,
            defaultBufferHours,
            Timestamp.from(windowStart)
        );
    }

    @Override
    public List<ConfirmedBookingSlot> findUpcomingConfirmedBookings(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    ) {
        return jdbcTemplate.query(
            """
            SELECT
                ro.id AS order_id,
                ro.public_code,
                ro.pickup_at AS start_at,
                COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?)) AS end_at,
                roi.quantity
            FROM rental_order_items roi
            JOIN rental_orders ro
              ON ro.shop_id = roi.shop_id AND ro.id = roi.order_id
            WHERE roi.shop_id = ?
              AND roi.variant_id = ?
              AND ro.status = 'CONFIRMED'
              AND ro.pickup_at < ?
              AND COALESCE(ro.block_end_at, ro.return_due_at + make_interval(hours => ?)) > ?
            ORDER BY ro.pickup_at ASC
            """,
            (rs, rowNum) -> new ConfirmedBookingSlot(
                rs.getObject("order_id", UUID.class),
                rs.getString("public_code"),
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
