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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false"
    }
)
class Part1CriticalFixesIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_part1_it")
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

    private record ApiResp(int status, JsonNode json, String rawBody) {}

    private record ShopFixture(String ownerToken, String shopId, String shopSlug, String productId, String variantId) {}

    @Test
    void listUnitsAndSchedule_succeedsWhenOrderIsHandedOver() throws Exception {
        ShopFixture shop = createShopWithVariant("p1t1", 2);

        ApiResp initialUnitsResp = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken());
        assertEquals(200, initialUnitsResp.status());
        assertEquals(2, initialUnitsResp.json().size());
        String unit1Id = initialUnitsResp.json().get(0).path("id").asString();

        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(3, ChronoUnit.DAYS);
        ApiResp orderResp = createConfirmedWalkIn(shop, "Nguyễn Thị Lan", "0909888777", pickup, ret);
        String orderId = orderResp.json().path("id").asString();
        String publicCode = orderResp.json().path("publicCode").asString();

        ApiResp handoverResp = handoverOrderWithUnit(shop, orderId, unit1Id);
        assertEquals(200, handoverResp.status(), "Handover should succeed: " + handoverResp.rawBody());

        // Regression check for P0-1: loadActiveOrderBriefs previously joined ro.customer_profile_id (500 SQL error)
        ApiResp unitsWhileOut = getJson("/v1/shops/" + shop.shopId() + "/rental-units", shop.ownerToken());
        assertEquals(200, unitsWhileOut.status(), "GET /rental-units must return 200 when an order is IN_PROGRESS: " + unitsWhileOut.rawBody());
        JsonNode outUnit = null;
        for (JsonNode node : unitsWhileOut.json()) {
            if (unit1Id.equals(node.path("id").asString())) {
                outUnit = node;
                break;
            }
        }
        assertNotNull(outUnit);
        assertEquals("OUT", outUnit.path("physicalCondition").asString());
        assertEquals(publicCode, outUnit.path("activeOrderCode").asString());
        assertEquals("Nguyễn Thị Lan", outUnit.path("activeCustomerName").asString());

        ApiResp readyUnits = getJson("/v1/shops/" + shop.shopId() + "/rental-units?condition=READY", shop.ownerToken());
        assertEquals(200, readyUnits.status(), "GET /rental-units?condition=READY must return 200: " + readyUnits.rawBody());
        assertEquals(1, readyUnits.json().size());

        ApiResp schedWhileOut = getJson("/v1/shops/" + shop.shopId() + "/rental-units/schedule", shop.ownerToken());
        assertEquals(200, schedWhileOut.status(), "GET /rental-units/schedule must return 200: " + schedWhileOut.rawBody());
        assertEquals(2, schedWhileOut.json().path("units").size());
    }

    @Test
    void expiredCleaningUnit_autoTransitionsToReadyAndAllowsNextHandover() throws Exception {
        ShopFixture shop = createShopWithVariant("p1t2a", 1);
        String unit1Id = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken())
            .json().get(0).path("id").asString();

        Instant pickup1 = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret1 = Instant.now().plus(2, ChronoUnit.DAYS);
        String order1Id = createConfirmedWalkIn(shop, "Khách 1", "0901000001", pickup1, ret1).json().path("id").asString();
        assertEquals(200, handoverOrderWithUnit(shop, order1Id, unit1Id).status());

        // Return Order 1 (defaults to CLEANING + 24h)
        ApiResp returnResp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + order1Id + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of("lateFee", 0, "damageFee", 0)),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, returnResp.status());

        // Simulate 25h elapsed: backdate actual_ready_at and block_end_at in DB without running scheduler
        jdbcTemplate.update(
            "UPDATE rental_units SET actual_ready_at = now() - interval '1 hour' WHERE id = ?::uuid",
            unit1Id
        );
        jdbcTemplate.update(
            "UPDATE rental_orders SET block_end_at = now() - interval '1 hour' WHERE id = ?::uuid",
            order1Id
        );

        // Lazy release on listUnits(READY) should return the unit as READY
        ApiResp readyUnits = getJson("/v1/shops/" + shop.shopId() + "/rental-units?condition=READY", shop.ownerToken());
        assertEquals(200, readyUnits.status());
        assertEquals(1, readyUnits.json().size(), "Expired CLEANING unit must auto-transition to READY");

        // Order 2 handover (auto-pick or explicit unit1Id) must succeed instead of 409 INSUFFICIENT_READY_UNITS
        Instant pickup2 = Instant.now().plus(3, ChronoUnit.DAYS);
        Instant ret2 = Instant.now().plus(4, ChronoUnit.DAYS);
        String order2Id = createConfirmedWalkIn(shop, "Khách 2", "0901000002", pickup2, ret2).json().path("id").asString();
        ApiResp handover2 = handoverOrderWithUnit(shop, order2Id, unit1Id);
        assertEquals(200, handover2.status(), "Handover after cleaning expiry must succeed: " + handover2.rawBody());
    }

    @Test
    void returnAllUnitsReady_releasesOrderBlockEndAtImmediately() throws Exception {
        ShopFixture shop = createShopWithVariant("p1t2b", 1);
        String unit1Id = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken())
            .json().get(0).path("id").asString();

        Instant pickup1 = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant ret1 = Instant.now().plus(2, ChronoUnit.HOURS);
        String order1Id = createConfirmedWalkIn(shop, "Khách Ready", "0902000001", pickup1, ret1).json().path("id").asString();
        assertEquals(200, handoverOrderWithUnit(shop, order1Id, unit1Id).status());

        ApiResp returnResp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + order1Id + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0,
                "damageFee", 0,
                "unitOutcomes", List.of(Map.of("rentalUnitId", unit1Id, "returnCondition", "READY"))
            )),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, returnResp.status());

        // Storefront availability for tomorrow should immediately be 1 (not blocked for 24h)
        Instant checkStart = Instant.now().plus(2, ChronoUnit.HOURS);
        Instant checkEnd = checkStart.plus(1, ChronoUnit.DAYS);
        ApiResp availResp = getJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/products/" + shop.productId()
                + "/rental-availability?pickupAt=" + checkStart + "&returnDueAt=" + checkEnd,
            null
        );
        assertEquals(200, availResp.status());
        assertEquals(1, availResp.json().path("variants").get(0).path("availableQuantity").asInt(),
            "Returning unit as READY must not block storefront for 24h");
    }

    @Test
    void markReadyFromCleaning_releasesOrderBlockEndAtWhenAllOrderUnitsReady() throws Exception {
        ShopFixture shop = createShopWithVariant("p1t2c", 1);
        String unit1Id = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken())
            .json().get(0).path("id").asString();

        Instant pickup1 = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant ret1 = Instant.now().plus(2, ChronoUnit.HOURS);
        String order1Id = createConfirmedWalkIn(shop, "Khách Giặt", "0903000001", pickup1, ret1).json().path("id").asString();
        assertEquals(200, handoverOrderWithUnit(shop, order1Id, unit1Id).status());

        ApiResp returnResp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + order1Id + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of("lateFee", 0, "damageFee", 0)),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, returnResp.status());

        // Mark unit READY in Inventory drawer
        ApiResp markReady = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-units/" + unit1Id + "/mark-ready",
            "{}",
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, markReady.status());

        // Storefront availability for tomorrow should now be 1
        Instant checkStart = Instant.now().plus(2, ChronoUnit.HOURS);
        Instant checkEnd = checkStart.plus(1, ChronoUnit.DAYS);
        ApiResp availResp = getJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/products/" + shop.productId()
                + "/rental-availability?pickupAt=" + checkStart + "&returnDueAt=" + checkEnd,
            null
        );
        assertEquals(200, availResp.status());
        assertEquals(1, availResp.json().path("variants").get(0).path("availableQuantity").asInt(),
            "Marking unit READY from cleaning must release order block_end_at");
    }

    @Test
    void releaseBufferEarlyOnOldOrder_doesNotFlipUnitCleaningFromNewerOrder() throws Exception {
        ShopFixture shop = createShopWithVariant("p1t2d", 1);
        String unit1Id = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken())
            .json().get(0).path("id").asString();

        // Order A: handover & return READY
        String orderA = createConfirmedWalkIn(
            shop, "Khách A", "0904000001",
            Instant.now().plus(1, ChronoUnit.HOURS),
            Instant.now().plus(2, ChronoUnit.HOURS)
        ).json().path("id").asString();
        assertEquals(200, handoverOrderWithUnit(shop, orderA, unit1Id).status());
        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderA + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0, "damageFee", 0,
                "unitOutcomes", List.of(Map.of("rentalUnitId", unit1Id, "returnCondition", "READY"))
            )),
            shop.ownerToken(),
            Map.of()
        ).status());

        // Order B: handover same unit1Id & return CLEANING
        String orderB = createConfirmedWalkIn(
            shop, "Khách B", "0904000002",
            Instant.now().plus(3, ChronoUnit.HOURS),
            Instant.now().plus(4, ChronoUnit.HOURS)
        ).json().path("id").asString();
        assertEquals(200, handoverOrderWithUnit(shop, orderB, unit1Id).status());
        assertEquals(200, postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderB + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of("lateFee", 0, "damageFee", 0)),
            shop.ownerToken(),
            Map.of()
        ).status());

        // Calling release-buffer-early on old Order A must NOT flip unit1Id out of Order B's CLEANING state
        ApiResp releaseOld = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderA + "/release-buffer-early",
            "{}",
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, releaseOld.status());

        ApiResp units = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken());
        assertEquals("CLEANING", units.json().get(0).path("physicalCondition").asString(),
            "release-buffer-early on old Order A must not corrupt Order B's CLEANING unit");
    }

    @Test
    void posSale_doesNotSend30MinuteHoldEmail_andStorefrontSaleNotificationTargetsSalesTab() throws Exception {
        long suffix = System.nanoTime();
        String ownerToken = registerAndLogin("p1t3_owner_" + suffix + "@dipxinh.vn");
        String slug = "p1t3-shop-" + suffix;
        ApiResp shopResp = postJson(
            "/v1/shops",
            objectMapper.writeValueAsString(Map.of("name", "Shop P1T3 " + suffix, "slug", slug)),
            ownerToken,
            Map.of()
        );
        assertEquals(201, shopResp.status());
        String shopId = shopResp.json().path("id").asString();

        assertEquals(200, sendJson(
            "PUT",
            "/v1/shops/" + shopId + "/settings",
            objectMapper.writeValueAsString(Map.of(
                "storeEnabled", true,
                "bankAccountInfo", "{\"bankName\":\"Vietcombank\",\"accountNumber\":\"0123456789\",\"accountName\":\"DIPXINH\"}"
            )),
            ownerToken,
            Map.of()
        ).status());

        ApiResp catResp = postJson(
            "/v1/shops/" + shopId + "/categories",
            objectMapper.writeValueAsString(Map.of("name", "Áo dài bán")),
            ownerToken,
            Map.of()
        );
        String catId = catResp.json().path("id").asString();

        ApiResp prodResp = postJson(
            "/v1/shops/" + shopId + "/products",
            objectMapper.writeValueAsString(Map.of(
                "categoryId", catId,
                "sku", "SALE-" + suffix,
                "title", "Áo Dài Lụa Bán",
                "supportsRental", false,
                "supportsSale", true,
                "isPublished", true,
                "includedAccessories", "[]",
                "images", "[]",
                "variants", List.of(Map.of(
                    "variantSku", "SALEVAR-" + suffix,
                    "sizeLabel", "M",
                    "colorLabel", "Trắng",
                    "salePrice", 500000
                ))
            )),
            ownerToken,
            Map.of()
        );
        assertEquals(201, prodResp.status());
        String variantId = prodResp.json().path("variants").get(0).path("id").asString();

        assertEquals(200, postJson(
            "/v1/shops/" + shopId + "/variants/" + variantId + "/sale-stock/adjust",
            objectMapper.writeValueAsString(Map.of("quantityDelta", 5, "reason", "Seed sale")),
            ownerToken,
            Map.of()
        ).status());

        // Customer places a storefront sale order first (so customer_profiles has contact_email)
        String custEmail = "p1t3_cust_" + suffix + "@dipxinh.vn";
        String custToken = registerAndLogin(custEmail);
        ApiResp sfCheckout = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/checkout",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Trần Thu Hà",
                "customerPhone", "0912345678",
                "customerEmail", custEmail,
                "pickupMethod", "IN_STORE",
                "items", List.of(Map.of("variantId", variantId, "quantity", 1))
            )),
            custToken,
            Map.of()
        );
        assertTrue(sfCheckout.status() == 200 || sfCheckout.status() == 201, "Storefront checkout failed: " + sfCheckout.rawBody());
        String sfOrderId = sfCheckout.json().path("id").asString();

        // Check storefront sale notification targetPath points to ?tab=sales
        String sfTargetPath = jdbcTemplate.queryForObject(
            "SELECT payload->>'targetPath' FROM notifications WHERE shop_id = ?::uuid AND payload->>'orderId' = ? LIMIT 1",
            String.class,
            shopId,
            sfOrderId
        );
        assertTrue(sfTargetPath != null && sfTargetPath.endsWith("/orders?tab=sales"),
            "Sale notification targetPath must include ?tab=sales, got: " + sfTargetPath);

        // Now returning customer buys in-store at POS (CASH, already PAID/COMPLETED)
        ApiResp posResp = postJson(
            "/v1/shops/" + shopId + "/sale-orders/pos",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Trần Thu Hà",
                "customerPhone", "0912345678",
                "pickupMethod", "IN_STORE",
                "paymentMethod", "CASH",
                "markCompleted", true,
                "items", List.of(Map.of("variantId", variantId, "quantity", 1))
            )),
            ownerToken,
            Map.of()
        );
        assertTrue(posResp.status() == 200 || posResp.status() == 201, "POS sale failed: " + posResp.rawBody());
        String posOrderId = posResp.json().path("id").asString();

        String posEmailPayload = jdbcTemplate.queryForObject(
            "SELECT payload::text FROM outbox_events WHERE shop_id = ?::uuid AND aggregate_id = ?::uuid LIMIT 1",
            String.class,
            shopId,
            posOrderId
        );
        assertNotNull(posEmailPayload);
        assertFalse(posEmailPayload.contains("30 phút"), "POS email must NOT tell paid customer to transfer within 30 minutes: " + posEmailPayload);
        assertFalse(posEmailPayload.contains("Giữ hàng"), "POS email must NOT say Giữ hàng: " + posEmailPayload);
    }

    @Test
    void register_enforcesMinPassword8_andPreservesSanitizedRedirectInVerificationEmail() throws Exception {
        long suffix = System.nanoTime();
        // 5-char password must now be rejected with 400
        ApiResp weakResp = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of(
                "email", "weak_" + suffix + "@dipxinh.vn",
                "password", "12345",
                "displayName", "Weak User"
            )),
            null,
            Map.of()
        );
        assertEquals(400, weakResp.status(), "Register with 5-char password must return 400");

        // Internal redirect must be preserved in verification email link
        String inviteEmail = "invitee_" + suffix + "@dipxinh.vn";
        ApiResp inviteReg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of(
                "email", inviteEmail,
                "password", "ValidPass123!",
                "displayName", "Invited Staff",
                "redirect", "/invitations/accept?token=tok123"
            )),
            null,
            Map.of()
        );
        assertEquals(201, inviteReg.status());
        String inviteVerifyPayload = jdbcTemplate.queryForObject(
            "SELECT payload::text FROM outbox_events WHERE event_type = 'USER_EMAIL_VERIFICATION' AND payload->>'toEmail' = ? ORDER BY created_at DESC LIMIT 1",
            String.class,
            inviteEmail
        );
        assertNotNull(inviteVerifyPayload);
        assertTrue(inviteVerifyPayload.contains("redirect=%2Finvitations%2Faccept%3Ftoken%3Dtok123"),
            "Verification link must carry encoded internal redirect: " + inviteVerifyPayload);

        // External redirect must be stripped
        String evilEmail = "evil_" + suffix + "@dipxinh.vn";
        ApiResp evilReg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of(
                "email", evilEmail,
                "password", "ValidPass123!",
                "displayName", "Evil Redirect",
                "redirect", "https://evil.example.com/phish"
            )),
            null,
            Map.of()
        );
        assertEquals(201, evilReg.status());
        String evilVerifyPayload = jdbcTemplate.queryForObject(
            "SELECT payload::text FROM outbox_events WHERE event_type = 'USER_EMAIL_VERIFICATION' AND payload->>'toEmail' = ? ORDER BY created_at DESC LIMIT 1",
            String.class,
            evilEmail
        );
        assertNotNull(evilVerifyPayload);
        assertFalse(evilVerifyPayload.contains("evil.example.com"),
            "External redirect must be stripped from verification link: " + evilVerifyPayload);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ApiResp createConfirmedWalkIn(
        ShopFixture shop,
        String name,
        String phone,
        Instant pickup,
        Instant ret
    ) throws Exception {
        ApiResp resp = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            objectMapper.writeValueAsString(Map.of(
                "customerName", name,
                "customerPhone", phone,
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(201, resp.status(), "Walk-in order creation failed: " + resp.rawBody());
        return resp;
    }

    private ApiResp handoverOrderWithUnit(ShopFixture shop, String orderId, String unitId) throws Exception {
        return postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + orderId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "CASH",
                "depositCollected", 500000,
                "unitAssignments", List.of(Map.of("variantId", shop.variantId(), "rentalUnitIds", List.of(unitId)))
            )),
            shop.ownerToken(),
            Map.of()
        );
    }

    private ShopFixture createShopWithVariant(String prefix, int rentalQty) throws Exception {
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

        assertEquals(200, sendJson(
            "PUT",
            "/v1/shops/" + shopId + "/settings",
            objectMapper.writeValueAsString(Map.of(
                "storeEnabled", true,
                "bankAccountInfo", "{\"bankName\":\"Vietcombank\",\"accountNumber\":\"0123456789\",\"accountName\":\"DIPXINH\"}"
            )),
            ownerToken,
            Map.of()
        ).status());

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
            "supportsSale", false,
            "isPublished", true,
            "includedAccessories", "[]",
            "images", "[]",
            "variants", List.of(Map.of(
                "variantSku", "VAR-" + suffix,
                "sizeLabel", "S",
                "colorLabel", "Đỏ",
                "rentalBasePrice", 400000,
                "rentalBaseDays", 1,
                "rentalExtraDayPrice", 100000,
                "securityDepositAmount", 500000
            ))
        ));
        ApiResp prodResp = postJson("/v1/shops/" + shopId + "/products", prodBody, ownerToken, Map.of());
        assertEquals(201, prodResp.status());
        String productId = prodResp.json().path("id").asString();
        String variantId = prodResp.json().path("variants").get(0).path("id").asString();

        ApiResp adjRental = postJson(
            "/v1/shops/" + shopId + "/variants/" + variantId + "/rental-stock/adjust",
            objectMapper.writeValueAsString(Map.of("totalDelta", rentalQty, "maintenanceDelta", 0, "reason", "IT seed")),
            ownerToken,
            Map.of()
        );
        assertEquals(200, adjRental.status());

        return new ShopFixture(ownerToken, shopId, slug, productId, variantId);
    }

    private String registerAndLogin(String email) throws Exception {
        ApiResp reg = postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "TestPass123!", "displayName", "IT Owner")),
            null,
            Map.of()
        );
        assertTrue(reg.status() == 200 || reg.status() == 201);
        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "TestPass123!")),
            null,
            Map.of()
        );
        assertEquals(200, login.status());
        return login.json().path("accessToken").asString();
    }

    private ApiResp getJson(String path, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode node = r.body().isBlank() ? objectMapper.nullNode() : objectMapper.readTree(r.body());
        return new ApiResp(r.statusCode(), node, r.body());
    }

    private ApiResp postJson(String path, String body, String token, Map<String, String> headers) throws Exception {
        return sendJson("POST", path, body, token, headers);
    }

    private ApiResp sendJson(String method, String path, String body, String token, Map<String, String> headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .header("Content-Type", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        headers.forEach(b::header);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode node = r.body().isBlank() ? objectMapper.nullNode() : objectMapper.readTree(r.body());
        return new ApiResp(r.statusCode(), node, r.body());
    }
}
