package com.dipxinh.booking.internal.application.service;

import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Monitors CONFIRMED rental orders whose pickup window has passed pickup_no_show_hours
 * without handover, notifies shop staff once, and sends a customer reminder email.
 */
@Service
public class RentalNoShowMonitorJob {

    private static final Logger log = LoggerFactory.getLogger(RentalNoShowMonitorJob.class);

    private record NoShowRow(
        UUID orderId,
        UUID shopId,
        String shopSlug,
        String shopName,
        String publicCode,
        Instant pickupAt,
        String customerName,
        String customerPhone,
        String customerEmail
    ) {}

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ShopNotificationApi shopNotificationApi;
    private final EmailOutboxApi emailOutboxApi;
    private final Clock clock;

    public RentalNoShowMonitorJob(
        JdbcTemplate jdbcTemplate,
        TransactionTemplate transactionTemplate,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.shopNotificationApi = shopNotificationApi;
        this.emailOutboxApi = emailOutboxApi;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 1_800_000L)
    public void runScheduled() {
        notifyNoShowOrders(Instant.now(clock));
    }

    public int notifyNoShowOrders(Instant now) {
        Timestamp nowTs = Timestamp.from(now);
        List<NoShowRow> rows = jdbcTemplate.query(
            """
            SELECT r.id AS order_id,
                   r.shop_id,
                   s.slug AS shop_slug,
                   s.name AS shop_name,
                   r.public_code,
                   r.pickup_at,
                   c.contact_name AS customer_name,
                   c.contact_phone AS customer_phone,
                   c.contact_email AS customer_email
            FROM rental_orders r
            JOIN shops s ON s.id = r.shop_id
            JOIN shop_settings ss ON ss.shop_id = r.shop_id
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.status = 'CONFIRMED'
              AND r.no_show_notified_at IS NULL
              AND (r.pickup_at + (ss.pickup_no_show_hours * interval '1 hour')) < ?
            """,
            (rs, rowNum) -> new NoShowRow(
                rs.getObject("order_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_slug"),
                rs.getString("shop_name"),
                rs.getString("public_code"),
                rs.getTimestamp("pickup_at").toInstant(),
                rs.getString("customer_name"),
                rs.getString("customer_phone"),
                rs.getString("customer_email")
            ),
            nowTs
        );

        int sent = 0;
        for (NoShowRow row : rows) {
            try {
                Boolean ok = transactionTemplate.execute(tx -> {
                    int updated = jdbcTemplate.update(
                        "UPDATE rental_orders SET no_show_notified_at = ? WHERE id = ? AND no_show_notified_at IS NULL",
                        nowTs,
                        row.orderId()
                    );
                    if (updated == 0) {
                        return false;
                    }

                    shopNotificationApi.notifyShopStaff(
                        row.shopId(),
                        "RENTAL_PICKUP_NO_SHOW",
                        row.orderId(),
                        Map.of(
                            "title", "Khách chưa đến nhận đơn thuê #" + row.publicCode(),
                            "message", row.customerName() + " (" + row.customerPhone() + ") đã quá giờ nhận đồ. Quản lý có thể liên hệ hoặc đánh dấu No-Show.",
                            "orderId", row.orderId().toString(),
                            "publicCode", row.publicCode(),
                            "targetPath", "/dashboard/" + row.shopSlug() + "/orders"
                        )
                    );

                    if (row.customerEmail() != null && !row.customerEmail().isBlank()) {
                        String subject = "[" + row.shopName() + "] Nhắc lịch nhận đồ đơn thuê #" + row.publicCode();
                        String text = "Đơn thuê #" + row.publicCode() + " tại " + row.shopName()
                            + " đã quá giờ nhận đồ dự kiến. Vui lòng liên hệ cửa hàng sớm để giữ lịch thuê.";
                        String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(row.customerName()) + "</strong>,</p>"
                            + "<p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
                        emailOutboxApi.enqueueEmail(
                            row.shopId(),
                            "RENTAL_PICKUP_NO_SHOW",
                            row.orderId(),
                            row.customerEmail(),
                            subject,
                            html,
                            text
                        );
                    }
                    return true;
                });
                if (Boolean.TRUE.equals(ok)) {
                    sent++;
                }
            } catch (Exception ex) {
                log.warn("Failed to notify no-show order id={}: {}", row.orderId(), ex.getMessage());
            }
        }
        return sent;
    }
}
