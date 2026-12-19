package com.dipxinh.identity.internal.application.service;

import com.dipxinh.shared.event.EmailOutboxRequestEvent;
import com.dipxinh.shared.event.ShopNotificationRequestEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SubscriptionExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpirationJob.class);
    private static final int GRACE_DAYS = 7;

    private record ExpiringSubscriptionRow(
        UUID subscriptionId,
        UUID shopId,
        String shopSlug,
        String shopName,
        String ownerEmail,
        String ownerDisplayName,
        String status
    ) {}

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public SubscriptionExpirationJob(
        JdbcTemplate jdbcTemplate,
        TransactionTemplate transactionTemplate,
        ApplicationEventPublisher eventPublisher,
        Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 3_600_000L)
    public void runScheduled() {
        processExpiredSubscriptions(Instant.now(clock));
    }

    public int processExpiredSubscriptions(Instant now) {
        Timestamp nowTs = Timestamp.from(now);
        Timestamp graceCutoffTs = Timestamp.from(now.minus(GRACE_DAYS, ChronoUnit.DAYS));

        List<ExpiringSubscriptionRow> toGrace = jdbcTemplate.query(
            """
            SELECT latest.id AS subscription_id,
                   latest.shop_id,
                   s.slug AS shop_slug,
                   s.name AS shop_name,
                   u.email AS owner_email,
                   u.display_name AS owner_display_name,
                   latest.status
            FROM (
                SELECT DISTINCT ON (shop_id) id, shop_id, status, ends_at
                FROM shop_subscriptions
                ORDER BY shop_id, created_at DESC
            ) latest
            JOIN shops s ON s.id = latest.shop_id
            JOIN app_users u ON u.id = s.owner_user_id
            WHERE latest.status IN ('TRIALING', 'ACTIVE')
              AND latest.ends_at IS NOT NULL
              AND latest.ends_at < ?
            """,
            (rs, rowNum) -> new ExpiringSubscriptionRow(
                rs.getObject("subscription_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_slug"),
                rs.getString("shop_name"),
                rs.getString("owner_email"),
                rs.getString("owner_display_name"),
                rs.getString("status")
            ),
            nowTs
        );

        List<ExpiringSubscriptionRow> toRestricted = jdbcTemplate.query(
            """
            SELECT latest.id AS subscription_id,
                   latest.shop_id,
                   s.slug AS shop_slug,
                   s.name AS shop_name,
                   u.email AS owner_email,
                   u.display_name AS owner_display_name,
                   latest.status
            FROM (
                SELECT DISTINCT ON (shop_id) id, shop_id, status, ends_at
                FROM shop_subscriptions
                ORDER BY shop_id, created_at DESC
            ) latest
            JOIN shops s ON s.id = latest.shop_id
            JOIN app_users u ON u.id = s.owner_user_id
            WHERE latest.status = 'GRACE_PERIOD'
              AND latest.ends_at IS NOT NULL
              AND latest.ends_at < ?
            """,
            (rs, rowNum) -> new ExpiringSubscriptionRow(
                rs.getObject("subscription_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_slug"),
                rs.getString("shop_name"),
                rs.getString("owner_email"),
                rs.getString("owner_display_name"),
                rs.getString("status")
            ),
            graceCutoffTs
        );

        int updated = 0;
        for (ExpiringSubscriptionRow row : toGrace) {
            updated += transitionSingle(row, "GRACE_PERIOD");
        }
        for (ExpiringSubscriptionRow row : toRestricted) {
            updated += transitionSingle(row, "RESTRICTED");
        }
        return updated;
    }

    private int transitionSingle(ExpiringSubscriptionRow row, String targetStatus) {
        try {
            Boolean changed = transactionTemplate.execute(tx -> {
                int count = jdbcTemplate.update(
                    "UPDATE shop_subscriptions SET status = ? WHERE id = ? AND status = ?",
                    targetStatus,
                    row.subscriptionId(),
                    row.status()
                );
                if (count == 0) {
                    return false;
                }

                boolean isRestricted = "RESTRICTED".equals(targetStatus);
                String templateCode = isRestricted ? "SUBSCRIPTION_RESTRICTED" : "SUBSCRIPTION_GRACE_PERIOD";
                String title = isRestricted
                    ? "Gói dịch vụ đã hết hạn — Cửa hàng bị hạn chế tạo đơn mới"
                    : "Gói dịch vụ đã hết hạn — Đang trong 7 ngày gia hạn";
                String message = isRestricted
                    ? "Gói SaaS của cửa hàng " + row.shopName() + " đã quá hạn 7 ngày. Bạn vẫn có thể trả đồ và hoàn cọc cho khách, nhưng không thể tạo đơn hoặc sản phẩm mới."
                    : "Gói SaaS của cửa hàng " + row.shopName() + " đã hết hạn. Vui lòng gia hạn trong vòng 7 ngày để tránh bị hạn chế tạo đơn mới.";

                eventPublisher.publishEvent(new ShopNotificationRequestEvent(
                    row.shopId(),
                    templateCode,
                    row.subscriptionId(),
                    Map.of(
                        "title", title,
                        "message", message,
                        "targetPath", "/dashboard/" + row.shopSlug() + "/settings"
                    )
                ));

                if (row.ownerEmail() != null && !row.ownerEmail().isBlank()) {
                    String subject = "[" + row.shopName() + "] " + title;
                    String text = "Xin chào " + row.ownerDisplayName() + ",\n\n" + message;
                    String html = "<p>Xin chào <strong>" + escapeHtml(row.ownerDisplayName()) + "</strong>,</p><p>"
                        + escapeHtml(message) + "</p>";
                    eventPublisher.publishEvent(new EmailOutboxRequestEvent(
                        row.shopId(),
                        templateCode,
                        row.subscriptionId(),
                        row.ownerEmail(),
                        subject,
                        html,
                        text
                    ));
                }
                return true;
            });
            return Boolean.TRUE.equals(changed) ? 1 : 0;
        } catch (Exception ex) {
            log.warn("Failed to transition subscription id={} to {}: {}", row.subscriptionId(), targetStatus, ex.getMessage());
            return 0;
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }
}
