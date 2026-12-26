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
class Part2GuestCheckoutIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_part2_it")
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
    void guestRentalCheckout_trackReportTransferAndSelfCancel_worksWithoutLogin() throws Exception {
        ShopFixture shop = createShopWithVariant("p2r1", 3, true);
        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);

        // 1. Guest creates rental order WITHOUT Authorization header
        ApiResp createResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Lê Thị Khách Vãng Lai",
                "customerPhone", "0909 111 222",
                "customerEmail", "guest_p2r1@dipxinh.vn",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            null,
            Map.of("Idempotency-Key", "guest-r1-" + System.nanoTime())
        );
        assertEquals(201, createResp.status(), "Guest rental checkout must succeed: " + createResp.rawBody());
        String publicCode = createResp.json().path("publicCode").asString();
        String trackingToken = createResp.json().path("trackingToken").asString();
        assertFalse(publicCode.isBlank());
        assertFalse(trackingToken.isBlank());
        assertEquals(shop.shopSlug(), createResp.json().path("shopSlug").asString());
        assertTrue(createResp.json().path("shopName").asString().contains("Shop p2r1"));

        // Email outbox should include tracking link with code + token
        String emailPayload = jdbcTemplate.queryForObject(
            "SELECT payload::text FROM outbox_events WHERE event_type = 'RENTAL_ORDER_CREATED' AND aggregate_id = ?::uuid LIMIT 1",
            String.class,
            createResp.json().path("id").asString()
        );
        assertNotNull(emailPayload);
        assertTrue(emailPayload.contains("/track?code=" + publicCode + "&token=" + trackingToken),
            "Email must contain public tracking URL: " + emailPayload);

        // 2. Track with wrong phone -> 404 (no existence leak)
        ApiResp wrongPhoneTrack = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders/track",
            objectMapper.writeValueAsString(Map.of("publicCode", publicCode, "customerPhone", "0999999999")),
            null,
            Map.of()
        );
        assertEquals(404, wrongPhoneTrack.status());

        // 3. Track with +84 formatted phone -> 200 (and trackingToken is NOT re-exposed)
        ApiResp okTrack = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders/track",
            objectMapper.writeValueAsString(Map.of("publicCode", publicCode, "customerPhone", "+84 909-111-222")),
            null,
            Map.of()
        );
        assertEquals(200, okTrack.status());
        assertEquals(publicCode, okTrack.json().path("publicCode").asString());
        assertTrue(okTrack.json().path("trackingToken").isNull());

        // 4. Guest reports transfer -> AWAITING_VERIFICATION
        ApiResp reportResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders/" + publicCode + "/report-transfer",
            objectMapper.writeValueAsString(Map.of("trackingToken", trackingToken, "transferProofRef", "VCB12345")),
            null,
            Map.of()
        );
        assertEquals(200, reportResp.status());
        assertEquals("AWAITING_VERIFICATION", reportResp.json().path("holdStage").asString());

        // 5. Guest self-cancels PENDING_PAYMENT order -> 200 CANCELLED
        ApiResp cancelResp = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders/" + publicCode + "/cancel",
            objectMapper.writeValueAsString(Map.of("customerPhone", "0909111222", "reason", "Đổi lịch sự kiện")),
            null,
            Map.of()
        );
        assertEquals(200, cancelResp.status());
        assertEquals("CANCELLED", cancelResp.json().path("status").asString());

        // 6. Self-cancelling an already-CANCELLED (non-PENDING_PAYMENT) order -> 409
        ApiResp cancelAgain = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders/" + publicCode + "/cancel",
            objectMapper.writeValueAsString(Map.of("customerPhone", "0909111222")),
            null,
            Map.of()
        );
        assertEquals(409, cancelAgain.status());
    }

    @Test
    void guestRentalCheckout_blocksUnconfiguredBank_andEnforcesMax2PendingPerNormalizedPhone() throws Exception {
        // 1. Unconfigured bank must return 400 SHOP_BANK_NOT_CONFIGURED
        ShopFixture unconfiguredShop = createShopWithVariant("p2nobank", 2, false);
        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);
        ApiResp noBankResp = postJson(
            "/v1/storefront/shops/" + unconfiguredShop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Test",
                "customerPhone", "0905123456",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", unconfiguredShop.variantId(), "quantity", 1))
            )),
            null,
            Map.of()
        );
        assertEquals(400, noBankResp.status());
        assertEquals("SHOP_BANK_NOT_CONFIGURED", noBankResp.json().path("code").asString());

        // 2. Max 2 active PENDING_PAYMENT orders per normalized phone at same shop
        ShopFixture shop = createShopWithVariant("p2cap", 5, true);
        String[] phoneVariants = { "0908 222 333", "+84908222333", "0908-222-333" };
        for (int i = 0; i < 2; i++) {
            ApiResp r = postJson(
                "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
                objectMapper.writeValueAsString(Map.of(
                    "customerName", "Spam Tester",
                    "customerPhone", phoneVariants[i],
                    "pickupAt", pickup.toString(),
                    "returnDueAt", ret.toString(),
                    "pickupMethod", "IN_STORE",
                    "acceptedTerms", true,
                    "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
                )),
                null,
                Map.of("Idempotency-Key", "cap-" + i + "-" + System.nanoTime())
            );
            assertEquals(201, r.status(), "Order #" + (i + 1) + " should succeed: " + r.rawBody());
        }

        ApiResp third = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Spam Tester",
                "customerPhone", phoneVariants[2],
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            null,
            Map.of("Idempotency-Key", "cap-3-" + System.nanoTime())
        );
        assertEquals(429, third.status(), "3rd concurrent pending order for same normalized phone must return 429");
        assertEquals("TOO_MANY_PENDING_ORDERS", third.json().path("code").asString());
    }

    @Test
    void loggedInCheckout_autoLinksExistingGuestProfileByNormalizedPhone() throws Exception {
        ShopFixture shop = createShopWithVariant("p2link", 3, true);
        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(4, ChronoUnit.DAYS);

        // 1. Guest places order with phone "0988 777 666"
        ApiResp guestOrder = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Cũ",
                "customerPhone", "0988 777 666",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            null,
            Map.of()
        );
        assertEquals(201, guestOrder.status());

        // 2. Customer registers/logs in and places order with "+84988777666"
        String buyerToken = registerAndLogin("p2link_buyer_" + System.nanoTime() + "@dipxinh.vn");
        ApiResp authOrder = postJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/rental-orders",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Cũ Đã Đăng Ký",
                "customerPhone", "+84988777666",
                "pickupAt", pickup.plus(5, ChronoUnit.DAYS).toString(),
                "returnDueAt", ret.plus(5, ChronoUnit.DAYS).toString(),
                "pickupMethod", "IN_STORE",
                "acceptedTerms", true,
                "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
            )),
            buyerToken,
            Map.of()
        );
        assertEquals(201, authOrder.status());

        // 3. Only 1 customer_profile exists for that phone, and /v1/me/rental-orders returns BOTH orders
        Integer profileCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM customer_profiles WHERE shop_id = ?::uuid AND normalized_phone = '0988777666'",
            Integer.class,
            shop.shopId()
        );
        assertEquals(1, profileCount, "Guest profile must be linked, not duplicated");

        ApiResp myOrders = getJson("/v1/me/rental-orders", buyerToken);
        assertEquals(200, myOrders.status());
        assertEquals(2, myOrders.json().size(), "Both previous guest order and new order must appear in /v1/me/rental-orders");
    }

    @Test
    void guestSaleCheckout_codAndBankTransfer_trackCancelAndSaleAvailability() throws Exception {
        long suffix = System.nanoTime();
        String ownerToken = registerAndLogin("p2s_owner_" + suffix + "@dipxinh.vn");
        String slug = "p2s-shop-" + suffix;

        ApiResp shopResp = postJson(
            "/v1/shops",
            objectMapper.writeValueAsString(Map.of("name", "Shop Sale P2 " + suffix, "slug", slug)),
            ownerToken,
            Map.of()
        );
        assertEquals(201, shopResp.status());
        String shopId = shopResp.json().path("id").asString();

        // Initially bankConfigured must be false
        ApiResp sfShopBefore = getJson("/v1/storefront/shops/" + slug, null);
        assertEquals(200, sfShopBefore.status());
        assertFalse(sfShopBefore.json().path("bankConfigured").asBoolean());

        String catId = postJson(
            "/v1/shops/" + shopId + "/categories",
            objectMapper.writeValueAsString(Map.of("name", "Áo dài bán P2")),
            ownerToken,
            Map.of()
        ).json().path("id").asString();

        ApiResp prodResp = postJson(
            "/v1/shops/" + shopId + "/products",
            objectMapper.writeValueAsString(Map.of(
                "categoryId", catId,
                "sku", "P2S-" + suffix,
                "title", "Áo Dài Gấm P2",
                "supportsRental", true,
                "supportsSale", true,
                "isPublished", true,
                "includedAccessories", "[]",
                "images", "[]",
                "variants", List.of(Map.of(
                    "variantSku", "P2SV-" + suffix,
                    "sizeLabel", "M",
                    "colorLabel", "Vàng",
                    "rentalBasePrice", 300000,
                    "rentalBaseDays", 1,
                    "rentalExtraDayPrice", 80000,
                    "securityDepositAmount", 400000,
                    "salePrice", 1200000
                ))
            )),
            ownerToken,
            Map.of()
        );
        assertEquals(201, prodResp.status());
        String productId = prodResp.json().path("id").asString();
        String variantId = prodResp.json().path("variants").get(0).path("id").asString();

        assertEquals(200, postJson(
            "/v1/shops/" + shopId + "/variants/" + variantId + "/sale-stock/adjust",
            objectMapper.writeValueAsString(Map.of("quantityDelta", 3, "reason", "Seed P2 sale")),
            ownerToken,
            Map.of()
        ).status());

        // mode=RENT alias should return this product
        ApiResp rentModeList = getJson("/v1/storefront/shops/" + slug + "/products?mode=RENT", null);
        assertEquals(200, rentModeList.status());
        assertEquals(1, rentModeList.json().size());

        // Sale availability should be 3
        ApiResp avail1 = getJson("/v1/storefront/shops/" + slug + "/products/" + productId + "/sale-availability", null);
        assertEquals(200, avail1.status());
        assertEquals(3, avail1.json().path("variants").get(0).path("availableQuantity").asInt());
        assertTrue(avail1.json().path("variants").get(0).path("inStock").asBoolean());

        // Without bank info: BANK_TRANSFER fails 400 SHOP_BANK_NOT_CONFIGURED, COD succeeds
        ApiResp bankFail = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/checkout",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mua CK",
                "customerPhone", "0907111222",
                "paymentMethod", "BANK_TRANSFER",
                "pickupMethod", "IN_STORE",
                "items", List.of(Map.of("variantId", variantId, "quantity", 1))
            )),
            null,
            Map.of()
        );
        assertEquals(400, bankFail.status());
        assertEquals("SHOP_BANK_NOT_CONFIGURED", bankFail.json().path("code").asString());

        ApiResp codOk = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/checkout",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mua COD",
                "customerPhone", "0907 111 222",
                "customerEmail", "cod_guest@dipxinh.vn",
                "paymentMethod", "COD",
                "pickupMethod", "LOCAL_DELIVERY",
                "deliveryAddress", "123 Lê Lợi, Q1",
                "items", List.of(Map.of("variantId", variantId, "quantity", 1))
            )),
            null,
            Map.of("Idempotency-Key", "cod-1-" + suffix)
        );
        assertEquals(200, codOk.status(), "Guest COD checkout must succeed: " + codOk.rawBody());
        String codCode = codOk.json().path("publicCode").asString();
        String codToken = codOk.json().path("trackingToken").asString();
        assertEquals("COD", codOk.json().path("paymentMethod").asString());
        assertFalse(codOk.json().path("holdExpiresAt").isNull(), "Unconfirmed COD order must carry a confirmation TTL");
        assertTrue(codOk.json().path("codConfirmedAt").isNull());
        assertFalse(codToken.isBlank());

        // Report transfer on COD must fail 400 COD_NO_TRANSFER_NEEDED
        ApiResp codReport = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/" + codCode + "/report-transfer",
            objectMapper.writeValueAsString(Map.of("trackingToken", codToken)),
            null,
            Map.of()
        );
        assertEquals(400, codReport.status());
        assertEquals("COD_NO_TRANSFER_NEEDED", codReport.json().path("code").asString());

        // Sale availability dropped to 2; configure bank and test BANK_TRANSFER + self-cancel
        ApiResp avail2 = getJson("/v1/storefront/shops/" + slug + "/products/" + productId + "/sale-availability", null);
        assertEquals(2, avail2.json().path("variants").get(0).path("availableQuantity").asInt());

        assertEquals(200, putJson(
            "/v1/shops/" + shopId + "/settings",
            objectMapper.writeValueAsString(Map.of(
                "storeEnabled", true,
                "bankAccountInfo", "{\"bankName\":\"MBBank\",\"accountNumber\":\"88889999\",\"accountName\":\"DIPXINH\"}"
            )),
            ownerToken
        ).status());

        ApiResp sfShopAfter = getJson("/v1/storefront/shops/" + slug, null);
        assertTrue(sfShopAfter.json().path("bankConfigured").asBoolean());

        ApiResp bankOk = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/checkout",
            objectMapper.writeValueAsString(Map.of(
                "customerName", "Khách Mua CK",
                "customerPhone", "0907333444",
                "paymentMethod", "BANK_TRANSFER",
                "pickupMethod", "IN_STORE",
                "items", List.of(Map.of("variantId", variantId, "quantity", 1))
            )),
            null,
            Map.of()
        );
        assertEquals(200, bankOk.status());
        String bankCode = bankOk.json().path("publicCode").asString();

        // Track with wrong phone -> 404; right phone -> 200
        assertEquals(404, postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/track",
            objectMapper.writeValueAsString(Map.of("publicCode", bankCode, "customerPhone", "0999000111")),
            null,
            Map.of()
        ).status());
        assertEquals(200, postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/track",
            objectMapper.writeValueAsString(Map.of("publicCode", bankCode, "customerPhone", "+84907333444")),
            null,
            Map.of()
        ).status());

        // Self-cancel pending BANK_TRANSFER order -> CANCELLED and stock restored to 2
        ApiResp cancelBank = postJson(
            "/v1/storefront/shops/" + slug + "/sale-orders/" + bankCode + "/cancel",
            objectMapper.writeValueAsString(Map.of("customerPhone", "0907333444", "reason", "Đổi ý")),
            null,
            Map.of()
        );
        assertEquals(200, cancelBank.status());
        assertEquals("CANCELLED", cancelBank.json().path("status").asString());

        ApiResp avail3 = getJson("/v1/storefront/shops/" + slug + "/products/" + productId + "/sale-availability", null);
        assertEquals(2, avail3.json().path("variants").get(0).path("availableQuantity").asInt());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ShopFixture createShopWithVariant(String prefix, int rentalQty, boolean configureBank) throws Exception {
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

        if (configureBank) {
            ApiResp settingsResp = putJson(
                "/v1/shops/" + shopId + "/settings",
                objectMapper.writeValueAsString(Map.of(
                    "storeEnabled", true,
                    "bankAccountInfo", "{\"bankName\":\"Techcombank\",\"accountNumber\":\"1900123456\",\"accountName\":\"DIPXINH\"}"
                )),
                ownerToken
            );
            assertEquals(200, settingsResp.status());
        }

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
            objectMapper.writeValueAsString(Map.of("email", email, "password", "TestPass123!", "displayName", "IT User")),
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

    private ApiResp putJson(String path, String body, String token) throws Exception {
        return sendJson("PUT", path, body, token, Map.of());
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
