package com.dipxinh;

import com.dipxinh.booking.internal.application.service.RentalOverdueReminderJob;
import com.dipxinh.identity.internal.application.service.SubscriptionExpirationJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false"
    }
)
class Part3OpsRbacFinanceIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_part3_it")
            .withUsername("test_user")
            .withPassword("test_password");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.security.cookie.secure", () -> "false");
        registry.add("app.security.csrf.require-origin", () -> "false");
    }

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SubscriptionExpirationJob subscriptionExpirationJob;

    @Autowired
    RentalOverdueReminderJob rentalOverdueReminderJob;

    private final HttpClient http = HttpClient.newBuilder().build();

    private record ApiResp(int status, JsonNode json, String rawBody) {}

    private record ShopFixture(String ownerToken, String shopId, String shopSlug, String productId, String variantId) {}

    @Test
    void saleRefundAccounting_crossPeriodAndChannelReconciliation_worksAccurately() throws Exception {
        ShopFixture shop = createShopWithVariant("p3t1", 5);

        // 1. Create a PAID POS sale order (500,000 VND CASH)
        ApiResp posResp = postJson(
            "/v1/shops/" + shop.shopId() + "/sale-orders/pos",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Trần Thị Minh",
                "customerPhone", "0909333444",
                "pickupMethod", "IN_STORE",
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(200, posResp.status(), posResp.rawBody());
        String orderId = posResp.json().get("id").asText();

        // Backdate paid_at & created_at to 4 days ago (Day 1) to simulate cross-period cancellation
        Instant fourDaysAgo = Instant.now().minus(4, ChronoUnit.DAYS);
        jdbcTemplate.update(
            "UPDATE sale_orders SET paid_at = ?, created_at = ? WHERE id = ?",
            Timestamp.from(fourDaysAgo),
            Timestamp.from(fourDaysAgo),
            UUID.fromString(orderId)
        );

        // 2. Cancel the PAID sale order today (Day 5) with explicit BANK_TRANSFER refund
        ApiResp cancelResp = postJson(
            "/v1/shops/" + shop.shopId() + "/sale-orders/" + orderId + "/cancel",
            objectMapper.writeValueAsString(Map.of(
                "reason", "Khách đổi ý trả hàng",
                "refundMethod", "BANK_TRANSFER"
            )),
            shop.ownerToken()
        );
        assertEquals(200, cancelResp.status(), cancelResp.rawBody());
        assertEquals("CANCELLED", cancelResp.json().get("status").asText());
        assertEquals(0, new BigDecimal("500000.00").compareTo(cancelResp.json().get("refundedAmount").decimalValue()));
        assertEquals("BANK_TRANSFER", cancelResp.json().get("refundMethod").asText());
        assertFalse(cancelResp.json().get("refundedAt").isNull());

        ZoneId hcm = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate day1 = fourDaysAgo.atZone(hcm).toLocalDate();
        LocalDate today = LocalDate.now(hcm);

        // 3. Day 1 ledger MUST still preserve original 500,000 IN
        ApiResp day1Ledger = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/cashflow-ledger?from=" + day1 + "&to=" + day1,
            shop.ownerToken()
        );
        assertEquals(200, day1Ledger.status(), day1Ledger.rawBody());
        assertEquals(0, new BigDecimal("500000.00").compareTo(day1Ledger.json().get("totalIn").decimalValue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(day1Ledger.json().get("totalOut").decimalValue()));

        // 4. Today's ledger MUST record 500,000 OUT (SALE_REFUND, BANK_TRANSFER)
        ApiResp todayLedger = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/cashflow-ledger?from=" + today + "&to=" + today,
            shop.ownerToken()
        );
        assertEquals(200, todayLedger.status(), todayLedger.rawBody());
        assertEquals(0, new BigDecimal("500000.00").compareTo(todayLedger.json().get("totalOut").decimalValue()));
        JsonNode refundItem = todayLedger.json().get("items").get(0);
        assertEquals("OUT", refundItem.get("direction").asText());
        assertEquals("SALE_REFUND", refundItem.get("category").asText());
        assertEquals("BANK_TRANSFER", refundItem.get("method").asText());

        // 5. Full-window analytics MUST reconcile kpis.totalRevenue == sum(byChannel.revenue) == 0.00
        ApiResp analytics = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/analytics?from=" + day1 + "&to=" + today,
            shop.ownerToken()
        );
        assertEquals(200, analytics.status(), analytics.rawBody());
        BigDecimal totalRevenue = analytics.json().get("kpis").get("totalRevenue").decimalValue();
        BigDecimal cashIn = analytics.json().get("kpis").get("cashIn").decimalValue();
        BigDecimal cashOut = analytics.json().get("kpis").get("cashOut").decimalValue();
        assertEquals(0, new BigDecimal("500000.00").compareTo(cashIn));
        assertEquals(0, new BigDecimal("500000.00").compareTo(cashOut));
        assertEquals(0, BigDecimal.ZERO.compareTo(totalRevenue));

        BigDecimal channelSum = BigDecimal.ZERO;
        for (JsonNode ch : analytics.json().get("byChannel")) {
            channelSum = channelSum.add(ch.get("revenue").decimalValue());
        }
        assertEquals(0, totalRevenue.compareTo(channelSum),
            "byChannel sum (" + channelSum + ") must equal kpis.totalRevenue (" + totalRevenue + ")");
    }

    @Test
    void subscriptionExpirationJob_transitionsGraceAndRestricted_andAllowsReturnSettlementWhileBlockingCreates() throws Exception {
        ShopFixture shop = createShopWithVariant("p3t2sub", 3);
        UUID shopUuid = UUID.fromString(shop.shopId());

        // Seed 2 rental units & create + handover a rental order BEFORE subscription expires
        ApiResp adjRental = postJson(
            "/v1/shops/" + shop.shopId() + "/variants/" + shop.variantId() + "/rental-stock/adjust",
            objectMapper.writeValueAsString(Map.of("totalDelta", 2, "maintenanceDelta", 0, "reason", "INIT_RENTAL")),
            shop.ownerToken()
        );
        assertEquals(200, adjRental.status(), adjRental.rawBody());

        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(3, ChronoUnit.DAYS);
        ApiResp walkIn = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Nguyễn Văn Thuê",
                "customerPhone", "0908111222",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(201, walkIn.status(), walkIn.rawBody());
        String rentalOrderId = walkIn.json().get("id").asText();

        ApiResp unitsResp = getJson(
            "/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(),
            shop.ownerToken()
        );
        assertEquals(200, unitsResp.status(), unitsResp.rawBody());
        String unitId = unitsResp.json().get(0).get("id").asText();

        ApiResp handover = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + rentalOrderId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "CASH",
                "unitAssignments", List.of(Map.of("orderItemId", walkIn.json().get("items").get(0).get("id").asText(), "rentalUnitIds", List.of(unitId)))
            )),
            shop.ownerToken()
        );
        assertEquals(200, handover.status(), handover.rawBody());

        // 1. Expire ends_at to 1 day ago -> GRACE_PERIOD
        Instant endsGrace = Instant.now().minus(1, ChronoUnit.DAYS);
        jdbcTemplate.update(
            "UPDATE shop_subscriptions SET starts_at = ?, ends_at = ? WHERE shop_id = ?",
            Timestamp.from(endsGrace.minus(30, ChronoUnit.DAYS)),
            Timestamp.from(endsGrace),
            shopUuid
        );
        int graceCount = subscriptionExpirationJob.processExpiredSubscriptions(Instant.now());
        assertTrue(graceCount >= 1);
        String subStatus1 = jdbcTemplate.queryForObject(
            "SELECT status FROM shop_subscriptions WHERE shop_id = ? ORDER BY created_at DESC LIMIT 1",
            String.class,
            shopUuid
        );
        assertEquals("GRACE_PERIOD", subStatus1);

        // 2. Expire ends_at to 8 days ago -> RESTRICTED
        Instant endsRestricted = Instant.now().minus(8, ChronoUnit.DAYS);
        jdbcTemplate.update(
            "UPDATE shop_subscriptions SET starts_at = ?, ends_at = ? WHERE shop_id = ?",
            Timestamp.from(endsRestricted.minus(30, ChronoUnit.DAYS)),
            Timestamp.from(endsRestricted),
            shopUuid
        );
        int restrictedCount = subscriptionExpirationJob.processExpiredSubscriptions(Instant.now());
        assertTrue(restrictedCount >= 1);
        String subStatus2 = jdbcTemplate.queryForObject(
            "SELECT status FROM shop_subscriptions WHERE shop_id = ? ORDER BY created_at DESC LIMIT 1",
            String.class,
            shopUuid
        );
        assertEquals("RESTRICTED", subStatus2);

        // 3. Under RESTRICTED: new walk-in & new product MUST be blocked (403 SUBSCRIPTION_RESTRICTED)
        ApiResp blockedWalkIn = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mới",
                "customerPhone", "0908333444",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "advancePaidImmediately", false,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(403, blockedWalkIn.status(), blockedWalkIn.rawBody());
        assertEquals("SUBSCRIPTION_RESTRICTED", blockedWalkIn.json().get("code").asText());

        ApiResp blockedProd = postJson(
            "/v1/shops/" + shop.shopId() + "/products",
            objectMapper.writeValueAsString(Map.of(
                "sku", "SKU-BLOCKED",
                "title", "Blocked",
                "supportsRental", true,
                "supportsSale", false,
                "isPublished", true,
                "variants", List.of(Map.of("variantSku", "SKU-BLOCKED-M", "sizeLabel", "M", "colorLabel", "Đen", "rentalBasePrice", 100000, "rentalBaseDays", 3, "rentalExtraDayPrice", 20000, "securityDepositAmount", 100000))
            )),
            shop.ownerToken()
        );
        assertEquals(403, blockedProd.status(), blockedProd.rawBody());
        assertEquals("SUBSCRIPTION_RESTRICTED", blockedProd.json().get("code").asText());

        // 4. Under RESTRICTED + SUSPENDED: reads & return-and-settle MUST still succeed (200 OK)
        jdbcTemplate.update("UPDATE shops SET status = 'SUSPENDED' WHERE id = ?", shopUuid);
        ApiResp listOrders = getJson("/v1/shops/" + shop.shopId() + "/rental-orders", shop.ownerToken());
        assertEquals(200, listOrders.status(), listOrders.rawBody());

        ApiResp settle = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + rentalOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0,
                "damageFee", 0,
                "refundMethod", "CASH",
                "extraChargeMethod", "CASH",
                "unitOutcomes", List.of(Map.of("rentalUnitId", unitId, "returnCondition", "READY"))
            )),
            shop.ownerToken()
        );
        assertEquals(200, settle.status(), settle.rawBody());
        assertEquals("COMPLETED", settle.json().get("status").asText());
    }

    @Test
    void productArchive_blocksWhenActiveOrderExists_andFreesProductLimitWhenArchived() throws Exception {
        ShopFixture shop = createShopWithVariant("p3t2arch", 3);

        // 1. Create a PENDING_PAYMENT sale order referencing the product
        ApiResp saleResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/sale-orders/checkout",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mua",
                "customerPhone", "0907555666",
                "pickupMethod", "IN_STORE",
                "paymentMethod", "COD",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            null
        );
        assertEquals(200, saleResp.status(), saleResp.rawBody());
        String saleOrderId = saleResp.json().get("id").asText();

        // 2. Archive while active order exists -> 409 PRODUCT_HAS_ACTIVE_ORDERS
        ApiResp delBlocked = deleteReq("/v1/shops/" + shop.shopId() + "/products/" + shop.productId(), shop.ownerToken());
        assertEquals(409, delBlocked.status(), delBlocked.rawBody());
        assertEquals("PRODUCT_HAS_ACTIVE_ORDERS", delBlocked.json().get("code").asText());

        // 3. Cancel pending order -> archive succeeds (204) & quota productUsed drops to 0
        ApiResp cancelSale = postJson(
            "/v1/shops/" + shop.shopId() + "/sale-orders/" + saleOrderId + "/cancel",
            objectMapper.writeValueAsString(Map.of("reason", "Hủy để xóa SP")),
            shop.ownerToken()
        );
        assertEquals(200, cancelSale.status(), cancelSale.rawBody());

        ApiResp delOk = deleteReq("/v1/shops/" + shop.shopId() + "/products/" + shop.productId(), shop.ownerToken());
        assertEquals(204, delOk.status(), delOk.rawBody());

        ApiResp subQuota = getJson("/v1/shops/" + shop.shopId() + "/subscription", shop.ownerToken());
        assertEquals(200, subQuota.status(), subQuota.rawBody());
        assertEquals(0L, subQuota.json().get("productUsed").asLong());
    }

    @Test
    void financialRbacAndAuthRateLimit_enforcesManagerOwnerAndCooldowns() throws Exception {
        ShopFixture shop = createShopWithVariant("p3t3", 3);
        UUID shopUuid = UUID.fromString(shop.shopId());

        // Seed 2 rental units
        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/variants/" + shop.variantId() + "/rental-stock/adjust",
            objectMapper.writeValueAsString(Map.of("totalDelta", 2, "maintenanceDelta", 0, "reason", "INIT")),
            shop.ownerToken()
        ).status());

        // Create STAFF & MANAGER users and attach memberships directly
        String staffToken = registerLoginAndAttachRole("staff_p3t3@dipxinh.vn", shopUuid, "STAFF");
        String managerToken = registerLoginAndAttachRole("mgr_p3t3@dipxinh.vn", shopUuid, "MANAGER");

        // 1. Overdue IN_PROGRESS rental order (returnDueAt 2 days ago) -> STAFF cannot waive lateFee, MANAGER can
        Instant pickup = Instant.now().minus(5, ChronoUnit.DAYS);
        Instant retDue = Instant.now().minus(2, ChronoUnit.DAYS);
        ApiResp walkIn1 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Trả Trễ",
                "customerPhone", "0906111222",
                "pickupAt", pickup.toString(),
                "returnDueAt", retDue.toString(),
                "pickupMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(201, walkIn1.status(), walkIn1.rawBody());
        String overdueOrderId = walkIn1.json().get("id").asText();

        ApiResp unitsResp = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken());
        String unitId1 = unitsResp.json().get(0).get("id").asText();
        String unitId2 = unitsResp.json().get(1).get("id").asText();

        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + overdueOrderId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "CASH",
                "unitAssignments", List.of(Map.of("orderItemId", walkIn1.json().get("items").get(0).get("id").asText(), "rentalUnitIds", List.of(unitId1)))
            )),
            shop.ownerToken()
        ).status());

        ApiResp staffWaive = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + overdueOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0,
                "damageFee", 0,
                "refundMethod", "CASH",
                "extraChargeMethod", "CASH",
                "unitOutcomes", List.of(Map.of("rentalUnitId", unitId1, "returnCondition", "READY"))
            )),
            staffToken
        );
        assertEquals(403, staffWaive.status(), staffWaive.rawBody());
        assertEquals("MANAGER_REQUIRED", staffWaive.json().get("code").asText());

        ApiResp mgrWaive = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + overdueOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0,
                "damageFee", 0,
                "refundMethod", "CASH",
                "extraChargeMethod", "CASH",
                "unitOutcomes", List.of(Map.of("rentalUnitId", unitId1, "returnCondition", "READY"))
            )),
            managerToken
        );
        assertEquals(200, mgrWaive.status(), mgrWaive.rawBody());

        Integer waiveAuditCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM audit_logs WHERE shop_id = ? AND action = 'RENTAL_WAIVE_LATE_FEE'",
            Integer.class,
            shopUuid
        );
        assertEquals(1, waiveAuditCount);

        // 2. STAFF cannot cancel CONFIRMED rental order
        ApiResp walkIn2 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Hủy Đơn",
                "customerPhone", "0906333444",
                "pickupAt", Instant.now().plus(3, ChronoUnit.DAYS).toString(),
                "returnDueAt", Instant.now().plus(5, ChronoUnit.DAYS).toString(),
                "pickupMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(201, walkIn2.status(), walkIn2.rawBody());
        String confirmedOrderId = walkIn2.json().get("id").asText();

        ApiResp staffCancel = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + confirmedOrderId + "/cancel",
            objectMapper.writeValueAsString(Map.of("reason", "Nhân viên tự hủy")),
            staffToken
        );
        assertEquals(403, staffCancel.status(), staffCancel.rawBody());
        assertEquals("MANAGER_REQUIRED", staffCancel.json().get("code").asText());

        // 3. MANAGER cannot change bankAccountInfo -> 403 OWNER_REQUIRED; OWNER can + audit log
        String newBankJson = "{\"bankName\":\"Vietcombank\",\"accountNumber\":\"0123456789\",\"accountName\":\"DIPXINH\"}";
        ApiResp mgrBank = putJson(
            "/v1/shops/" + shop.shopId() + "/settings",
            objectMapper.writeValueAsString(Map.of("bankAccountInfo", newBankJson)),
            managerToken
        );
        assertEquals(403, mgrBank.status(), mgrBank.rawBody());
        assertEquals("OWNER_REQUIRED", mgrBank.json().get("code").asText());

        ApiResp ownerBank = putJson(
            "/v1/shops/" + shop.shopId() + "/settings",
            objectMapper.writeValueAsString(Map.of("bankAccountInfo", newBankJson)),
            shop.ownerToken()
        );
        assertEquals(200, ownerBank.status(), ownerBank.rawBody());
        Integer bankAuditCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM audit_logs WHERE shop_id = ? AND action = 'SHOP_UPDATE_BANK_ACCOUNT'",
            Integer.class,
            shopUuid
        );
        assertEquals(1, bankAuditCount);

        // 4. Forgot-password twice within 60s -> 429 PASSWORD_RESET_TOO_FAST
        ApiResp fp1 = postJson(
            "/v1/auth/forgot-password",
            objectMapper.writeValueAsString(Map.of("email", "staff_p3t3@dipxinh.vn")),
            null
        );
        assertEquals(202, fp1.status(), fp1.rawBody());

        ApiResp fp2 = postJson(
            "/v1/auth/forgot-password",
            objectMapper.writeValueAsString(Map.of("email", "staff_p3t3@dipxinh.vn")),
            null
        );
        assertEquals(429, fp2.status(), fp2.rawBody());
        assertEquals("PASSWORD_RESET_TOO_FAST", fp2.json().get("code").asText());
    }

    @Test
    void opsCrmFittingOverdueAndHtmlEscape_worksEndToEnd() throws Exception {
        ShopFixture shop = createShopWithVariant("p3t4", 2);
        UUID shopUuid = UUID.fromString(shop.shopId());

        // Seed 1 rental unit
        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/variants/" + shop.variantId() + "/rental-stock/adjust",
            objectMapper.writeValueAsString(Map.of("totalDelta", 1, "maintenanceDelta", 0, "reason", "INIT")),
            shop.ownerToken()
        ).status());

        // Configure bank for storefront rental
        assertEquals(200, putJson(
            "/v1/shops/" + shop.shopId() + "/settings",
            objectMapper.writeValueAsString(Map.of("bankAccountInfo", "{\"bankName\":\"VCB\",\"accountNumber\":\"999999\",\"accountName\":\"SHOP\"}")),
            shop.ownerToken()
        ).status());

        // 1. Storefront guest rental with <script> in customerName -> reject-transfer cancels & HTML-escapes email
        ApiResp guestRental = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "<script>alert(1)</script> Lan",
                "customerPhone", "0905111222",
                "customerEmail", "lan_p3t4@dipxinh.vn",
                "pickupAt", Instant.now().plus(2, ChronoUnit.DAYS).toString(),
                "returnDueAt", Instant.now().plus(4, ChronoUnit.DAYS).toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            null
        );
        assertEquals(201, guestRental.status(), guestRental.rawBody());
        String guestOrderId = guestRental.json().get("id").asText();
        String customerId = guestRental.json().get("customer").get("id").asText();

        ApiResp rejectResp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + guestOrderId + "/reject-transfer",
            objectMapper.writeValueAsString(Map.of("reason", "<b>Sai</b> nội dung CK")),
            shop.ownerToken()
        );
        assertEquals(200, rejectResp.status(), rejectResp.rawBody());
        assertEquals("CANCELLED", rejectResp.json().get("status").asText());

        String outboxPayload = jdbcTemplate.queryForObject(
            "SELECT payload::text FROM outbox_events WHERE aggregate_id = ? AND event_type = 'RENTAL_TRANSFER_REJECTED' ORDER BY created_at DESC LIMIT 1",
            String.class,
            UUID.fromString(guestOrderId)
        );
        assertNotNull(outboxPayload);
        assertFalse(outboxPayload.contains("<script>"), "Email HTML must escape <script>");
        assertTrue(outboxPayload.contains("&lt;script&gt;"), "Email HTML must contain escaped &lt;script&gt;");

        // 2. CRM update customer + filter orders by customerId
        ApiResp crmUpdate = putJson(
            "/v1/shops/" + shop.shopId() + "/customers/" + customerId,
            objectMapper.writeValueAsString(Map.of(
                "contactName", "Lan VIP",
                "contactPhone", "0905111222",
                "contactEmail", "lan_p3t4@dipxinh.vn",
                "measurements", "{\"bust\":86,\"waist\":64}",
                "crmNotes", "Khách quen",
                "riskFlag", "VIP"
            )),
            shop.ownerToken()
        );
        assertEquals(200, crmUpdate.status(), crmUpdate.rawBody());
        assertEquals("VIP", crmUpdate.json().get("riskFlag").asText());

        ApiResp filteredRentals = getJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders?customerId=" + customerId + "&page=0&size=10",
            shop.ownerToken()
        );
        assertEquals(200, filteredRentals.status(), filteredRentals.rawBody());
        assertEquals(1, filteredRentals.json().size());

        // 3. Overdue IN_PROGRESS rental -> RentalOverdueReminderJob sends reminder once
        ApiResp walkInOverdue = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Quá Hạn",
                "customerPhone", "0905333444",
                "customerEmail", "overdue_p3t4@dipxinh.vn",
                "pickupAt", Instant.now().minus(5, ChronoUnit.DAYS).toString(),
                "returnDueAt", Instant.now().minus(2, ChronoUnit.DAYS).toString(),
                "pickupMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken()
        );
        assertEquals(201, walkInOverdue.status(), walkInOverdue.rawBody());
        String overdueId = walkInOverdue.json().get("id").asText();
        ApiResp unitsResp = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken());
        String unitId = unitsResp.json().get(0).get("id").asText();
        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + overdueId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "CASH",
                "unitAssignments", List.of(Map.of("orderItemId", walkInOverdue.json().get("items").get(0).get("id").asText(), "rentalUnitIds", List.of(unitId)))
            )),
            shop.ownerToken()
        ).status());

        int sent1 = rentalOverdueReminderJob.sendOverdueReminders(Instant.now());
        assertTrue(sent1 >= 1);
        int sent2 = rentalOverdueReminderJob.sendOverdueReminders(Instant.now());
        assertEquals(0, sent2, "Overdue reminder must only be sent once per order");

        // 4. Staff create fitting & reschedule
        Instant slot1 = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(2).atTime(10, 0).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        Instant slot2 = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(2).atTime(11, 0).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        ApiResp fitCreate = postJson(
            "/v1/shops/" + shop.shopId() + "/fitting-appointments",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Lan VIP",
                "customerPhone", "0905111222",
                "customerEmail", "lan_p3t4@dipxinh.vn",
                "startsAt", slot1.toString(),
                "variantIds", List.of(shop.variantId())
            )),
            shop.ownerToken()
        );
        assertEquals(201, fitCreate.status(), fitCreate.rawBody());
        String fitId = fitCreate.json().get("id").asText();

        ApiResp fitReschedule = patchJson(
            "/v1/shops/" + shop.shopId() + "/fitting-appointments/" + fitId + "/reschedule",
            objectMapper.writeValueAsString(Map.of("startsAt", slot2.toString())),
            shop.ownerToken()
        );
        assertEquals(200, fitReschedule.status(), fitReschedule.rawBody());
        assertEquals(slot2, Instant.parse(fitReschedule.json().get("startsAt").asText()));
    }

    private String registerLoginAndAttachRole(String email, UUID shopId, String roleCode) throws Exception {
        ApiResp reg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", "Secret1234!",
                "displayName", roleCode + " User"
            )),
            null
        );
        assertEquals(201, reg.status(), reg.rawBody());
        UUID userId = UUID.fromString(reg.json().get("id").asText());

        UUID roleId = jdbcTemplate.queryForObject(
            "SELECT id FROM shop_roles WHERE shop_id = ? AND code = ?",
            UUID.class,
            shopId,
            roleCode
        );
        jdbcTemplate.update(
            "INSERT INTO shop_memberships (shop_id, user_id, role_id, status, joined_at) VALUES (?, ?, ?, 'ACTIVE', now())",
            shopId,
            userId,
            roleId
        );

        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Secret1234!")),
            null
        );
        assertEquals(200, login.status(), login.rawBody());
        return login.json().get("accessToken").asText();
    }

    private ShopFixture createShopWithVariant(String suffix, int saleQty) throws Exception {
        String email = "owner_" + suffix + "@dipxinh.vn";
        String slug = "shop-" + suffix;

        ApiResp reg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", "Secret1234!",
                "displayName", "Chủ shop " + suffix
            )),
            null
        );
        assertEquals(201, reg.status(), reg.rawBody());

        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Secret1234!")),
            null
        );
        assertEquals(200, login.status(), login.rawBody());
        String token = login.json().get("accessToken").asText();

        ApiResp shopResp = postJson(
            "/v1/shops",
            objectMapper.writeValueAsString(Map.of("name", "Tiệm " + suffix, "slug", slug)),
            token
        );
        assertEquals(201, shopResp.status(), shopResp.rawBody());
        String shopId = shopResp.json().get("id").asText();

        ApiResp prodResp = postJson(
            "/v1/shops/" + shopId + "/products",
            objectMapper.writeValueAsString(Map.of(
                "sku", "SKU-" + suffix.toUpperCase(),
                "title", "Áo dài " + suffix,
                "supportsRental", true,
                "supportsSale", true,
                "isPublished", true,
                "variants", List.of(Map.of(
                    "variantSku", "SKU-" + suffix.toUpperCase() + "-M",
                    "sizeLabel", "M",
                    "colorLabel", "Đỏ",
                    "rentalBasePrice", 300000,
                    "rentalBaseDays", 3,
                    "rentalExtraDayPrice", 80000,
                    "securityDepositAmount", 400000,
                    "salePrice", 500000
                ))
            )),
            token
        );
        assertEquals(201, prodResp.status(), prodResp.rawBody());
        String productId = prodResp.json().get("id").asText();
        String variantId = prodResp.json().get("variants").get(0).get("id").asText();

        ApiResp adjSale = postJson(
            "/v1/shops/" + shopId + "/variants/" + variantId + "/sale-stock/adjust",
            objectMapper.writeValueAsString(Map.of(
                "quantityDelta", saleQty,
                "reason", "INIT_SALE"
            )),
            token
        );
        assertEquals(200, adjSale.status(), adjSale.rawBody());

        return new ShopFixture(token, shopId, slug, productId, variantId);
    }

    private ApiResp getJson(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = resp.body() != null && !resp.body().isBlank() ? objectMapper.readTree(resp.body()) : null;
        return new ApiResp(resp.statusCode(), json, resp.body());
    }

    private ApiResp deleteReq(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .DELETE();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = resp.body() != null && !resp.body().isBlank() ? objectMapper.readTree(resp.body()) : null;
        return new ApiResp(resp.statusCode(), json, resp.body());
    }

    private ApiResp postJson(String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = resp.body() != null && !resp.body().isBlank() ? objectMapper.readTree(resp.body()) : null;
        return new ApiResp(resp.statusCode(), json, resp.body());
    }

    private ApiResp putJson(String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = resp.body() != null && !resp.body().isBlank() ? objectMapper.readTree(resp.body()) : null;
        return new ApiResp(resp.statusCode(), json, resp.body());
    }

    private ApiResp patchJson(String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = resp.body() != null && !resp.body().isBlank() ? objectMapper.readTree(resp.body()) : null;
        return new ApiResp(resp.statusCode(), json, resp.body());
    }
}
