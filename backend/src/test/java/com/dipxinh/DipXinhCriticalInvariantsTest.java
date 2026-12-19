package com.dipxinh;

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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false",
        "app.security.rate-limit.auth-per-ip-10m=500"
    }
)
class DipXinhCriticalInvariantsTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_it")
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

    private final HttpClient http = HttpClient.newBuilder().build();

    private record ApiResp(int status, JsonNode json, List<String> setCookies) {}

    private record ShopFixture(String ownerToken, String shopId, String shopSlug, String variantId) {}

    // -------------------------------------------------------------------------
    // Test 1: 10 concurrent rental bookings for 2 available dresses -> 2 OK, 8 HTTP 409
    // -------------------------------------------------------------------------
    @Test
    void test1_shouldPreventRentalOverbookingUnderConcurrency() throws Exception {
        ShopFixture shop = createShopWithVariant("t1", 2, 0);

        // Pre-create 10 distinct customer tokens so each thread acts as an independent buyer
        List<String> buyerTokens = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            buyerTokens.add(registerAndLogin("t1_buyer_" + i + "_" + System.nanoTime() + "@dipxinh.vn"));
        }

        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);

        List<ApiResp> responses = runConcurrently(10, idx -> {
            String body = objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Thuê " + idx,
                "customerPhone", "09010000" + String.format("%02d", idx),
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            ));
            return postJson(
                "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
                body,
                buyerTokens.get(idx),
                Map.of("Idempotency-Key", "t1-key-" + idx)
            );
        });

        long createdCount = responses.stream().filter(r -> r.status() == 201).count();
        long conflictCount = responses.stream()
            .filter(r -> r.status() == 409 && "INSUFFICIENT_RENTAL_STOCK".equals(r.json().path("code").asString()))
            .count();

        assertEquals(2L, createdCount, "Exactly 2 concurrent rental bookings must succeed for 2 units");
        assertEquals(8L, conflictCount, "Remaining 8 bookings must fail with 409 INSUFFICIENT_RENTAL_STOCK");
    }

    // -------------------------------------------------------------------------
    // Test 2: 4 concurrent fitting bookings for capacity=2 slot -> 2 OK, 2 HTTP 409
    // -------------------------------------------------------------------------
    @Test
    void test2_shouldPreventFittingSlotOverflowUnderConcurrency() throws Exception {
        ShopFixture shop = createShopWithVariant("t2", 2, 0);

        String policyBody = objectMapper.writeValueAsString(Map.of(
            "slotMinutes", 30,
            "capacity", 2,
            "bufferMinutes", 0
        ));
        ApiResp policyUpdate = putJson("/v1/shops/" + shop.shopId() + "/fitting-policy", policyBody, shop.ownerToken());
        assertEquals(200, policyUpdate.status());

        String tomorrow = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).toString();
        ApiResp slotsResp = getJson("/v1/storefront/shops/" + shop.shopSlug() + "/fitting-slots?date=" + tomorrow, null);
        assertEquals(200, slotsResp.status());
        String targetSlot = slotsResp.json().path("slots").get(0).path("startsAt").asString();

        List<ApiResp> responses = runConcurrently(4, idx -> {
            String body = objectMapper.writeValueAsString(Map.of(
                "startsAt", targetSlot,
                "customerName", "Khách Thử " + idx,
                "customerPhone", "09120000" + String.format("%02d", idx),
                "variantIds", List.of(shop.variantId()),
                "notes", "Concurrent fitting"
            ));
            return postJson("/v1/storefront/shops/" + shop.shopSlug() + "/fitting-appointments", body, null, Map.of());
        });

        long okCount = responses.stream().filter(r -> r.status() == 201).count();
        long fullCount = responses.stream()
            .filter(r -> r.status() == 409 && "FITTING_SLOT_FULL".equals(r.json().path("code").asString()))
            .count();

        assertEquals(2L, okCount, "Exactly 2 fitting appointments must fit capacity=2");
        assertEquals(2L, fullCount, "Remaining 2 bookings must receive 409 FITTING_SLOT_FULL");
    }

    // -------------------------------------------------------------------------
    // Test 3: 5 concurrent sale checkouts for last 1 dress -> 1 OK, 4 HTTP 409
    // -------------------------------------------------------------------------
    @Test
    void test3_shouldPreventNegativeOrOversoldSaleStockUnderConcurrency() throws Exception {
        ShopFixture shop = createShopWithVariant("t3", 0, 1);

        List<String> buyerTokens = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            buyerTokens.add(registerAndLogin("t3_buyer_" + i + "_" + System.nanoTime() + "@dipxinh.vn"));
        }

        List<ApiResp> responses = runConcurrently(5, idx -> {
            String body = objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mua " + idx,
                "customerPhone", "09330000" + String.format("%02d", idx),
                "pickupMethod", "IN_STORE",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            ));
            return postJson(
                "/v1/storefront/shops/" + shop.shopSlug() + "/sale-orders/checkout",
                body,
                buyerTokens.get(idx),
                Map.of("Idempotency-Key", "t3-key-" + idx)
            );
        });

        long okCount = responses.stream().filter(r -> r.status() == 200).count();
        long conflictCount = responses.stream()
            .filter(r -> r.status() == 409 && "INSUFFICIENT_SALE_STOCK".equals(r.json().path("code").asString()))
            .count();

        assertEquals(1L, okCount, "Exactly 1 buyer must reserve the last available item");
        assertEquals(4L, conflictCount, "Remaining 4 buyers must receive 409 INSUFFICIENT_SALE_STOCK");

        Map<String, Object> stockRow = jdbcTemplate.queryForMap(
            "SELECT quantity_on_hand, quantity_reserved FROM sale_stock WHERE shop_id = ?::uuid AND variant_id = ?::uuid",
            shop.shopId(),
            shop.variantId()
        );
        assertEquals(1, ((Number) stockRow.get("quantity_on_hand")).intValue());
        assertEquals(1, ((Number) stockRow.get("quantity_reserved")).intValue());
    }

    // -------------------------------------------------------------------------
    // Test 4: 1-step deposit settlement accuracy & duplicate Idempotency-Key guard
    // -------------------------------------------------------------------------
    @Test
    void test4_shouldCalculateSettlementAccuratelyAndPreventDuplicateRefundOnIdempotencyReplay() throws Exception {
        ShopFixture shop = createShopWithVariant("t4", 3, 0);

        String walkInBody = objectMapper.writeValueAsString(Map.of(
            "customerName", "Khách Walk-in Tất Toán",
            "customerPhone", "0944111222",
            "pickupAt", Instant.now().plus(1, ChronoUnit.HOURS).toString(),
            "returnDueAt", Instant.now().plus(2, ChronoUnit.DAYS).toString(),
            "pickupMethod", "IN_STORE",
            "returnMethod", "IN_STORE",
            "advancePaidImmediately", true,
            "paymentMethod", "CASH",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));
        ApiResp created = postJson("/v1/shops/" + shop.shopId() + "/rental-orders/walk-in", walkInBody, shop.ownerToken(), Map.of());
        assertEquals(201, created.status());
        String orderId = created.json().path("id").asString();

        String handoverBody = objectMapper.writeValueAsString(Map.of(
            "paymentMethod", "CASH",
            "depositCollected", 500000
        ));
        ApiResp handedOver = postJson("/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/handover", handoverBody, shop.ownerToken(), Map.of());
        assertEquals(200, handedOver.status());

        // Settle twice with same Idempotency-Key: lateFee 50,000 + damageFee 100,000 -> refund 350,000
        String settleKey = "settle-replay-" + System.nanoTime();
        String settleBody = objectMapper.writeValueAsString(Map.of(
            "lateFee", 50000,
            "damageFee", 100000,
            "refundMethod", "CASH",
            "settlementNote", "Khấu trừ trễ 50k + hư hỏng nhẹ 100k"
        ));

        ApiResp settle1 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/return-and-settle",
            settleBody,
            shop.ownerToken(),
            Map.of("Idempotency-Key", settleKey)
        );
        ApiResp settle2 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/return-and-settle",
            settleBody,
            shop.ownerToken(),
            Map.of("Idempotency-Key", settleKey)
        );

        assertEquals(200, settle1.status());
        assertEquals(200, settle2.status());
        assertEquals(0, new BigDecimal("350000.00").compareTo(new BigDecimal(settle1.json().path("depositRefunded").asString())));
        assertEquals(0, new BigDecimal("350000.00").compareTo(new BigDecimal(settle2.json().path("depositRefunded").asString())));
        assertEquals(0, new BigDecimal("0.00").compareTo(new BigDecimal(settle1.json().path("extraChargeCollected").asString())));

        Integer refundMovementCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM deposit_movements dm
            JOIN deposit_accounts da ON da.shop_id = dm.shop_id AND da.id = dm.account_id
            WHERE da.shop_id = ?::uuid AND da.order_id = ?::uuid AND dm.movement_type = 'REFUND'
            """,
            Integer.class,
            shop.shopId(),
            orderId
        );
        assertEquals(1, refundMovementCount, "Replay with same Idempotency-Key must only create 1 REFUND ledger movement");
    }

    // -------------------------------------------------------------------------
    // Test 5: Cross-tenant isolation (403/404) & refresh-token replay revocation (401)
    // -------------------------------------------------------------------------
    @Test
    void test5_shouldEnforceCrossTenantIsolationAndRevokeSessionOnRefreshReplay() throws Exception {
        ShopFixture shopA = createShopWithVariant("t5a", 1, 1);
        ShopFixture shopB = createShopWithVariant("t5b", 1, 1);

        // Staff/Owner of Shop A must be rejected on Shop B's private endpoints
        assertEquals(403, getJson("/v1/shops/" + shopB.shopId() + "/rental-orders", shopA.ownerToken()).status());
        assertEquals(403, getJson("/v1/shops/" + shopB.shopId() + "/inventory", shopA.ownerToken()).status());
        assertEquals(403, getJson("/v1/shops/" + shopB.shopId() + "/fitting-appointments", shopA.ownerToken()).status());
        assertEquals(403, getJson("/v1/shops/" + shopB.shopId() + "/sale-orders", shopA.ownerToken()).status());
        assertEquals(403, getJson("/v1/shops/" + shopB.shopId() + "/reports/summary", shopA.ownerToken()).status());

        // Refresh Token Rotation + Replay Detection
        String userEmail = "t5_replay_" + System.nanoTime() + "@dipxinh.vn";
        String regBody = objectMapper.writeValueAsString(Map.of(
            "email", userEmail,
            "password", "Password@123",
            "displayName", "Replay Test User"
        ));
        assertEquals(201, postJson("/v1/auth/register", regBody, null, Map.of()).status());

        String loginBody = objectMapper.writeValueAsString(Map.of("email", userEmail, "password", "Password@123"));
        ApiResp loginResp = postJson("/v1/auth/login", loginBody, null, Map.of());
        assertEquals(200, loginResp.status());
        String refreshCookie1 = extractCookie(loginResp.setCookies(), "refreshToken");
        assertNotNull(refreshCookie1, "Login must issue HttpOnly refreshToken cookie");

        // Normal rotation R1 -> R2 succeeds
        ApiResp refresh1 = postJson("/v1/auth/refresh", null, null, Map.of("Cookie", "refreshToken=" + refreshCookie1));
        assertEquals(200, refresh1.status());
        String refreshCookie2 = extractCookie(refresh1.setCookies(), "refreshToken");
        assertNotNull(refreshCookie2);
        assertNotEquals(refreshCookie1, refreshCookie2);

        // Replay old R1 -> triggers 401 and revokes entire session
        ApiResp replayResp = postJson("/v1/auth/refresh", null, null, Map.of("Cookie", "refreshToken=" + refreshCookie1));
        assertEquals(401, replayResp.status(), "Reusing rotated refresh token must fail with 401");

        // Subsequent use of R2 must ALSO fail with 401 because the whole session was revoked
        ApiResp revokedResp = postJson("/v1/auth/refresh", null, null, Map.of("Cookie", "refreshToken=" + refreshCookie2));
        assertEquals(401, revokedResp.status(), "Active refresh token from compromised session must be revoked");
    }

    // -------------------------------------------------------------------------
    // Test 6: Sale hold expiration on reportTransfer without self-deadlock
    // -------------------------------------------------------------------------
    @Test
    void test6_shouldExpireSaleHoldAndReleaseStockWithoutDeadlock() throws Exception {
        ShopFixture shop = createShopWithVariant("t6", 0, 3);
        String buyerToken = registerAndLogin("t6_buyer_" + System.nanoTime() + "@dipxinh.vn");

        String checkoutBody = objectMapper.writeValueAsString(Map.of(
            "customerName", "Khách Mua Hết Hạn",
            "customerPhone", "0906000001",
            "pickupMethod", "IN_STORE",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 2))
        ));
        ApiResp orderResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/sale-orders/checkout",
            checkoutBody,
            buyerToken,
            Map.of("Idempotency-Key", "t6-checkout-" + System.nanoTime())
        );
        assertEquals(200, orderResp.status());
        String orderId = orderResp.json().path("id").asString();

        // Backdate hold_expires_at in DB
        jdbcTemplate.update(
            "UPDATE sale_orders SET hold_expires_at = NOW() - INTERVAL '5 minutes' WHERE id = ?::uuid",
            orderId
        );

        ApiResp reportResp = postJson(
            "/v1/me/sale-orders/" + orderId + "/report-transfer",
            objectMapper.writeValueAsString(Map.of("transferProofRef", "FT-EXPIRED")),
            buyerToken,
            Map.of()
        );
        assertEquals(400, reportResp.status());

        String dbStatus = jdbcTemplate.queryForObject(
            "SELECT status FROM sale_orders WHERE id = ?::uuid",
            String.class,
            orderId
        );
        Integer reserved = jdbcTemplate.queryForObject(
            "SELECT quantity_reserved FROM sale_stock WHERE variant_id = ?::uuid",
            Integer.class,
            shop.variantId()
        );
        assertEquals("EXPIRED", dbStatus);
        assertEquals(0, reserved);
    }

    // -------------------------------------------------------------------------
    // Test 7: Return & Settle when fees > depositCollected -> ledger never negative
    // -------------------------------------------------------------------------
    @Test
    void test7_shouldSettleWithFeesExceedingDepositWithoutNegativeLedger() throws Exception {
        ShopFixture shop = createShopWithVariant("t7", 2, 0);
        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(3, ChronoUnit.DAYS);

        String walkInBody = objectMapper.writeValueAsString(Map.of(
            "customerName", "Khách Phí Vượt Cọc",
            "customerPhone", "0907000001",
            "pickupAt", pickup.toString(),
            "returnDueAt", ret.toString(),
            "pickupMethod", "IN_STORE",
            "returnMethod", "IN_STORE",
            "advancePaidImmediately", true,
            "paymentMethod", "CASH",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));
        ApiResp created = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            walkInBody,
            shop.ownerToken(),
            Map.of("Idempotency-Key", "t7-walkin-" + System.nanoTime())
        );
        assertEquals(201, created.status());
        String orderId = created.json().path("id").asString();

        ApiResp handover = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "CASH",
                "depositCollected", 500000,
                "accessoriesChecklist", List.of()
            )),
            shop.ownerToken(),
            Map.of("Idempotency-Key", "t7-ho-" + System.nanoTime())
        );
        assertEquals(200, handover.status());

        ApiResp settle = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 300000,
                "damageFee", 400000,
                "refundMethod", "CASH",
                "accessoriesChecklist", List.of()
            )),
            shop.ownerToken(),
            Map.of("Idempotency-Key", "t7-ret-" + System.nanoTime())
        );
        assertEquals(200, settle.status());
        assertEquals(0, settle.json().path("depositRefunded").asLong());
        assertEquals(200000, settle.json().path("extraChargeCollected").asLong());

        String accountStatus = jdbcTemplate.queryForObject(
            "SELECT status FROM deposit_accounts WHERE order_id = ?::uuid",
            String.class,
            orderId
        );
        assertEquals("CLOSED", accountStatus);
    }

    // -------------------------------------------------------------------------
    // Test 8: Idempotency-Key isolated across actors & orders
    // -------------------------------------------------------------------------
    @Test
    void test8_shouldIsolateIdempotencyKeyAcrossCustomers() throws Exception {
        ShopFixture shop = createShopWithVariant("t8", 5, 0);
        String buyerA = registerAndLogin("t8_a_" + System.nanoTime() + "@dipxinh.vn");
        String buyerB = registerAndLogin("t8_b_" + System.nanoTime() + "@dipxinh.vn");

        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);
        String sharedKey = "shared-idem-" + System.nanoTime();

        String bodyA = objectMapper.writeValueAsString(Map.of(
            "customerName", "Buyer A",
            "customerPhone", "0908000001",
            "pickupAt", pickup.toString(),
            "returnDueAt", ret.toString(),
            "pickupMethod", "IN_STORE",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));
        String bodyB = objectMapper.writeValueAsString(Map.of(
            "customerName", "Buyer B",
            "customerPhone", "0908000002",
            "pickupAt", pickup.toString(),
            "returnDueAt", ret.toString(),
            "pickupMethod", "IN_STORE",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));

        ApiResp respA = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            bodyA,
            buyerA,
            Map.of("Idempotency-Key", sharedKey)
        );
        ApiResp respB = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            bodyB,
            buyerB,
            Map.of("Idempotency-Key", sharedKey)
        );
        assertEquals(201, respA.status());
        assertEquals(409, respB.status());
        assertNotEquals(respA.json().path("id").asString(), respB.json().path("id").asString());
    }

    // -------------------------------------------------------------------------
    // Test 9: STAFF blocked from /reports/summary & /settings, allowed on /reports/today-desk
    // -------------------------------------------------------------------------
    @Test
    void test9_shouldEnforceStaffRbacOnReportsAndSettings() throws Exception {
        ShopFixture shop = createShopWithVariant("t9", 2, 0);
        String staffEmail = "t9_staff_" + System.nanoTime() + "@dipxinh.vn";
        String staffToken = registerAndLogin(staffEmail);

        ApiResp inviteResp = postJson(
            "/v1/shops/" + shop.shopId() + "/invitations",
            objectMapper.writeValueAsString(Map.of("email", staffEmail, "roleCode", "STAFF")),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(201, inviteResp.status());
        String inviteToken = inviteResp.json().path("inviteToken").asString();

        // Check outbox_events queued invitation email
        Integer outboxCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM outbox_events WHERE event_type = 'SHOP_STAFF_INVITATION'",
            Integer.class
        );
        assertNotNull(outboxCount);
        assertTrue(outboxCount >= 1);

        ApiResp acceptResp = postJson(
            "/v1/invitations/accept",
            objectMapper.writeValueAsString(Map.of("token", inviteToken)),
            staffToken,
            Map.of()
        );
        assertEquals(200, acceptResp.status());

        ApiResp summaryResp = getJson("/v1/shops/" + shop.shopId() + "/reports/summary", staffToken);
        assertEquals(403, summaryResp.status());

        ApiResp settingsResp = putJson(
            "/v1/shops/" + shop.shopId() + "/settings",
            objectMapper.writeValueAsString(Map.of("storeEnabled", false)),
            staffToken
        );
        assertEquals(403, settingsResp.status());

        ApiResp deskResp = getJson("/v1/shops/" + shop.shopId() + "/reports/today-desk", staffToken);
        assertEquals(200, deskResp.status());
        assertTrue(deskResp.json().path("rentalRevenue").isMissingNode());
    }

    // -------------------------------------------------------------------------
    // Test 10: Anonymous fitting does not overwrite PII or leak email
    // -------------------------------------------------------------------------
    @Test
    void test10_shouldNotOverwriteCustomerPiiOrLeakEmailOnAnonymousFitting() throws Exception {
        ShopFixture shop = createShopWithVariant("t10", 2, 0);
        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);

        ApiResp orderResp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "VIP Customer",
                "customerPhone", "0910000999",
                "customerEmail", "vip@dipxinh.vn",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken(),
            Map.of("Idempotency-Key", "t10-seed-" + System.nanoTime())
        );
        assertEquals(201, orderResp.status());

        String tomorrow = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1).toString();
        ApiResp slotsResp = getJson("/v1/storefront/shops/" + shop.shopSlug() + "/fitting-slots?date=" + tomorrow, null);
        assertEquals(200, slotsResp.status());
        String firstAvailableStart = null;
        for (JsonNode s : slotsResp.json().path("slots")) {
            if (s.path("isAvailable").asBoolean()) {
                firstAvailableStart = s.path("startsAt").asString();
                break;
            }
        }
        assertNotNull(firstAvailableStart);

        ApiResp fitResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/fitting-appointments",
            objectMapper.writeValueAsString(Map.of(
                "startsAt", firstAvailableStart,
                "customerName", "Attacker",
                "customerPhone", "0910000999",
                "customerEmail", "attacker@evil.com",
                "variantIds", List.of(shop.variantId())
            )),
            null,
            Map.of()
        );
        assertEquals(201, fitResp.status());
        assertTrue(fitResp.json().path("customerEmail").isNull() || fitResp.json().path("customerEmail").isMissingNode());

        String savedEmail = jdbcTemplate.queryForObject(
            "SELECT contact_email FROM customer_profiles WHERE shop_id = ?::uuid AND contact_phone = '0910000999'",
            String.class,
            shop.shopId()
        );
        assertEquals("vip@dipxinh.vn", savedEmail);
    }

    // -------------------------------------------------------------------------
    // Test 11: Long User-Agent truncation & 401 RFC-9457 on invalid JWT
    // -------------------------------------------------------------------------
    @Test
    void test11_shouldTruncateLongUserAgentAndReturn401OnInvalidToken() throws Exception {
        String email = "t11_" + System.nanoTime() + "@dipxinh.vn";
        ApiResp reg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123", "displayName", "T11")),
            null,
            Map.of()
        );
        assertEquals(201, reg.status());

        String longUa = "Mozilla/5.0 " + "A".repeat(260);
        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123")),
            null,
            Map.of("User-Agent", longUa)
        );
        assertEquals(200, login.status());

        ApiResp unauth = getJson("/v1/me", "invalid.jwt.token");
        assertEquals(401, unauth.status());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ShopFixture createShopWithVariant(String prefix, int rentalQty, int saleQty) throws Exception {
        long suffix = System.nanoTime();
        String ownerToken = registerAndLogin(prefix + "_owner_" + suffix + "@dipxinh.vn");
        String slug = prefix + "-shop-" + suffix;

        ApiResp shopResp = postJson(
            "/v1/shops",
            objectMapper.writeValueAsString(Map.of("name", "Shop " + prefix + " " + suffix, "slug", slug)),
            ownerToken,
            Map.of()
        );
        assertEquals(201, shopResp.status());
        String shopId = shopResp.json().path("id").asString();

        ApiResp settingsResp = putJson(
            "/v1/shops/" + shopId + "/settings",
            objectMapper.writeValueAsString(Map.of(
                "storeEnabled", true,
                "bankAccountInfo", "{\"bankName\":\"Vietcombank\",\"accountNumber\":\"0123456789\",\"accountName\":\"DIPXINH TEST\"}"
            )),
            ownerToken
        );
        assertEquals(200, settingsResp.status());

        ApiResp catResp = postJson(
            "/v1/shops/" + shopId + "/categories",
            objectMapper.writeValueAsString(Map.of("name", "Áo dài " + prefix)),
            ownerToken,
            Map.of()
        );
        assertEquals(201, catResp.status());
        String catId = catResp.json().path("id").asString();

        String prodBody = objectMapper.writeValueAsString(Map.of(
            "categoryId", catId,
            "sku", prefix.toUpperCase() + "-" + suffix,
            "title", "Mẫu Thiết Kế " + prefix,
            "supportsRental", true,
            "supportsSale", true,
            "isPublished", true,
            "includedAccessories", "[]",
            "images", "[]",
            "variants", List.of(Map.of(
                "variantSku", "VAR-" + suffix,
                "sizeLabel", "M",
                "colorLabel", "Trắng",
                "rentalBasePrice", 800000,
                "rentalBaseDays", 3,
                "rentalExtraDayPrice", 150000,
                "securityDepositAmount", 500000,
                "salePrice", 1500000
            ))
        ));
        ApiResp prodResp = postJson("/v1/shops/" + shopId + "/products", prodBody, ownerToken, Map.of());
        assertEquals(201, prodResp.status());
        String variantId = prodResp.json().path("variants").get(0).path("id").asString();

        if (rentalQty > 0) {
            ApiResp adjRental = postJson(
                "/v1/shops/" + shopId + "/variants/" + variantId + "/rental-stock/adjust",
                objectMapper.writeValueAsString(Map.of("totalDelta", rentalQty, "maintenanceDelta", 0, "reason", "IT seed")),
                ownerToken,
                Map.of()
            );
            assertEquals(200, adjRental.status());
        }
        if (saleQty > 0) {
            ApiResp adjSale = postJson(
                "/v1/shops/" + shopId + "/variants/" + variantId + "/sale-stock/adjust",
                objectMapper.writeValueAsString(Map.of("quantityDelta", saleQty, "reason", "IT seed")),
                ownerToken,
                Map.of()
            );
            assertEquals(200, adjSale.status());
        }

        return new ShopFixture(ownerToken, shopId, slug, variantId);
    }

    private String registerAndLogin(String email) throws Exception {
        ApiResp reg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123", "displayName", "IT User")),
            null,
            Map.of()
        );
        assertEquals(201, reg.status());
        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123")),
            null,
            Map.of()
        );
        assertEquals(200, login.status());
        return login.json().path("accessToken").asString();
    }

    private List<ApiResp> runConcurrently(int threads, IntCallable<ApiResp> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ApiResp>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                return task.call(idx);
            }));
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS), "All worker threads must become ready");
        start.countDown();

        List<ApiResp> results = new ArrayList<>();
        for (Future<ApiResp> f : futures) {
            results.add(f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdownNow();
        return results;
    }

    @FunctionalInterface
    interface IntCallable<T> {
        T call(int idx) throws Exception;
    }

    private ApiResp getJson(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .GET()
            .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return parseResp(resp);
    }

    private ApiResp postJson(String path, String jsonBody, String token, Map<String, String> extraHeaders) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .POST(jsonBody != null ? HttpRequest.BodyPublishers.ofString(jsonBody) : HttpRequest.BodyPublishers.noBody())
            .header("Content-Type", "application/json")
            .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        extraHeaders.forEach(builder::header);
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return parseResp(resp);
    }

    private ApiResp putJson(String path, String jsonBody, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .PUT(HttpRequest.BodyPublishers.ofString(jsonBody))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return parseResp(resp);
    }

    private ApiResp parseResp(HttpResponse<String> resp) {
        JsonNode node = objectMapper.createObjectNode();
        if (resp.body() != null && !resp.body().isBlank()) {
            try {
                node = objectMapper.readTree(resp.body());
            } catch (Exception ignored) {
                // Keep empty node for non-JSON responses
            }
        }
        return new ApiResp(resp.statusCode(), node, resp.headers().allValues("Set-Cookie"));
    }

    private static String extractCookie(List<String> setCookies, String name) {
        for (String header : setCookies) {
            for (String part : header.split(";")) {
                String trimmed = part.trim();
                if (trimmed.startsWith(name + "=")) {
                    return trimmed.substring(name.length() + 1);
                }
            }
        }
        return null;
    }
}
