package com.dipxinh.booking.internal.application.service;

import com.dipxinh.inventory.api.RentalStockApi;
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
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class RentalOverdueReminderJob {

    private static final Logger log = LoggerFactory.getLogger(RentalOverdueReminderJob.class);

    private record OverdueOrderRow(
        UUID orderId,
        UUID shopId,
        String shopSlug,
        String shopName,
        String publicCode,
        Instant returnDueAt,
        int bufferHours,
        String customerName,
        String customerPhone,
        String customerEmail
    ) {}

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ShopNotificationApi shopNotificationApi;
    private final EmailOutboxApi emailOutboxApi;
    private final RentalStockApi rentalStockApi;
    private final Clock clock;

    public RentalOverdueReminderJob(
        JdbcTemplate jdbcTemplate,
        TransactionTemplate transactionTemplate,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        RentalStockApi rentalStockApi,
        Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.shopNotificationApi = shopNotificationApi;
        this.emailOutboxApi = emailOutboxApi;
        this.rentalStockApi = rentalStockApi;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 1_800_000L)
    public void runScheduled() {
        sendOverdueReminders(Instant.now(clock));
    }

    public int sendOverdueReminders(Instant now) {
        Timestamp nowTs = Timestamp.from(now);
        List<OverdueOrderRow> overdueRows = jdbcTemplate.query(
            """
            SELECT r.id AS order_id,
                   r.shop_id,
                   s.slug AS shop_slug,
                   s.name AS shop_name,
                   r.public_code,
                   r.return_due_at,
                   ss.post_return_buffer_hours,
                   c.contact_name AS customer_name,
                   c.contact_phone AS customer_phone,
                   c.contact_email AS customer_email
            FROM rental_orders r
            JOIN shops s ON s.id = r.shop_id
            JOIN shop_settings ss ON ss.shop_id = r.shop_id
            JOIN customer_profiles c ON c.shop_id = r.shop_id AND c.id = r.customer_id
            WHERE r.status = 'IN_PROGRESS'
              AND r.overdue_notified_at IS NULL
              AND (r.return_due_at + (ss.late_return_grace_minutes * interval '1 minute')) < ?
            """,
            (rs, rowNum) -> new OverdueOrderRow(
                rs.getObject("order_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_slug"),
                rs.getString("shop_name"),
                rs.getString("public_code"),
                rs.getTimestamp("return_due_at").toInstant(),
                rs.getInt("post_return_buffer_hours"),
                rs.getString("customer_name"),
                rs.getString("customer_phone"),
                rs.getString("customer_email")
            ),
            nowTs
        );

        int sent = 0;
        for (OverdueOrderRow row : overdueRows) {
            try {
                Boolean ok = transactionTemplate.execute(tx -> {
                    int updated = jdbcTemplate.update(
                        "UPDATE rental_orders SET overdue_notified_at = ? WHERE id = ? AND overdue_notified_at IS NULL",
                        nowTs,
                        row.orderId()
                    );
                    if (updated == 0) {
                        return false;
                    }

                    shopNotificationApi.notifyShopStaff(
                        row.shopId(),
                        "RENTAL_OVERDUE_REMINDER",
                        row.orderId(),
                        Map.of(
                            "title", "Đơn thuê quá hạn trả #" + row.publicCode(),
                            "message", row.customerName() + " (" + row.customerPhone() + ") đã quá hạn trả đồ.",
                            "orderId", row.orderId().toString(),
                            "publicCode", row.publicCode(),
                            "targetPath", "/dashboard/" + row.shopSlug() + "/orders"
                        )
                    );

                    if (row.customerEmail() != null && !row.customerEmail().isBlank()) {
                        String subject = "[" + row.shopName() + "] Nhắc nhở trả đồ đơn thuê #" + row.publicCode();
                        String text = "Đơn thuê #" + row.publicCode() + " tại " + row.shopName()
                            + " đã quá hạn trả đồ. Vui lòng liên hệ cửa hàng để sắp xếp hoàn trả sớm nhất.";
                        String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(row.customerName()) + "</strong>,</p>"
                            + "<p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
                        emailOutboxApi.enqueueEmail(
                            row.shopId(),
                            "RENTAL_OVERDUE_REMINDER",
                            row.orderId(),
                            row.customerEmail(),
                            subject,
                            html,
                            text
                        );
                    }

                    // Check domino overbooking collision for upcoming CONFIRMED orders within 48h
                    List<UUID> variantIds = jdbcTemplate.query(
                        "SELECT DISTINCT variant_id FROM rental_order_items WHERE shop_id = ? AND order_id = ?",
                        (rs, i) -> rs.getObject("variant_id", UUID.class),
                        row.shopId(),
                        row.orderId()
                    );
                    Set<String> impactedCodes = new LinkedHashSet<>();
                    Instant horizon = now.plus(48, ChronoUnit.HOURS);
                    for (UUID variantId : variantIds) {
                        impactedCodes.addAll(
                            rentalStockApi.findConflictingConfirmedOrderCodes(
                                row.shopId(), variantId, now, horizon, Math.max(0, row.bufferHours())
                            )
                        );
                    }
                    if (!impactedCodes.isEmpty()) {
                        String impactedLabel = String.join(", ", impactedCodes);
                        shopNotificationApi.notifyShopStaff(
                            row.shopId(),
                            "RENTAL_OVERDUE_OVERBOOKING_RISK",
                            row.orderId(),
                            Map.of(
                                "title", "Nguy cơ trễ lịch giao đồ do đơn #" + row.publicCode() + " trả muộn",
                                "message", "Đơn #" + row.publicCode() + " quá hạn có thể ảnh hưởng đơn sắp giao: " + impactedLabel + ".",
                                "orderId", row.orderId().toString(),
                                "publicCode", row.publicCode(),
                                "affectedOrders", impactedLabel,
                                "targetPath", "/dashboard/" + row.shopSlug() + "/orders"
                            )
                        );
                    }
                    return true;
                });
                if (Boolean.TRUE.equals(ok)) {
                    sent++;
                }
            } catch (Exception ex) {
                log.warn("Failed to send overdue reminder for order id={}: {}", row.orderId(), ex.getMessage());
            }
        }
        return sent;
    }
}
