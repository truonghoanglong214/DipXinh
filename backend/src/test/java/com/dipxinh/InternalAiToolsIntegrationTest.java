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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false",
        "app.ai.internal-key=test-secret-ai-key-2026",
        "app.ai.enabled=false"
    }
)
class InternalAiToolsIntegrationTest {

    private static final String AI_KEY = "test-secret-ai-key-2026";

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_ai_tools_it")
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
    void shouldRejectMissingOrWrongInternalServiceKey() throws Exception {
        ShopFixture shop = createShopWithProduct("aikey", "Váy Dạ Hội Đỏ", "Đỏ", "M", 2, 3, true);

        ApiResp noKey = request("GET", "/v1/internal/ai/shops/" + shop.shopId() + "/context", null, null, null);
        assertEquals(401, noKey.status(), "Missing X-Internal-Service-Key must return 401");

        ApiResp wrongKey = request("GET", "/v1/internal/ai/shops/" + shop.shopId() + "/context", null, "wrong-key", null);
        assertEquals(401, wrongKey.status(), "Wrong X-Internal-Service-Key must return 401");
    }

    @Test
    void shouldIsolateCatalogSearchAndReflectRealSweepLineAvailabilityAndLookupOrderSafely() throws Exception {
        ShopFixture shopA = createShopWithProduct("aispa", "Áo Dài Lụa Sen Hồng", "Hồng", "S", 1, 2, true);
        ShopFixture shopB = createShopWithProduct("aispb", "Áo Dài Secret Shop B", "Hồng", "S", 5, 5, true);

        // Unpublished product in shop A must not appear in AI catalog search
        createProduct(shopA.ownerToken(), shopA.shopId(), "Váy Nháp Chưa Đăng", "Đen", "M", 1, 1, false);

        // 1. Context
        ApiResp ctxResp = request("GET", "/v1/internal/ai/shops/" + shopA.shopId() + "/context", null, AI_KEY, null);
        assertEquals(200, ctxResp.status(), ctxResp.rawBody());
        assertEquals(shopA.shopSlug(), ctxResp.json().path("shopSlug").asString());
        assertTrue(ctxResp.json().path("aiStylistEnabled").asBoolean());

        // 2. Catalog search (accent-insensitive) strictly scoped to shopA and published only
        ApiResp searchResp = request(
            "POST",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/catalog/search",
            null,
            AI_KEY,
            Map.of("query", "ao dai sen", "mode", "RENT", "limit", 10)
        );
        assertEquals(200, searchResp.status(), searchResp.rawBody());
        assertEquals(1, searchResp.json().size(), "Must return only shopA published match: " + searchResp.rawBody());
        assertEquals(shopA.productId(), searchResp.json().get(0).path("productId").asString());
        assertFalse(searchResp.rawBody().contains("Secret Shop B"), "Must never leak shopB products");
        assertFalse(searchResp.rawBody().contains("Nháp Chưa Đăng"), "Must never leak unpublished products");

        // 3. Availability reflects real booked rental order (usable=1, booked=1 => available=0)
        Instant pickup = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant ret = pickup.plus(2, ChronoUnit.DAYS);

        ApiResp availBefore = request(
            "POST",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/availability/check",
            null,
            AI_KEY,
            Map.of("variantIds", List.of(shopA.variantId()), "pickupAt", pickup.toString(), "returnDueAt", ret.toString())
        );
        assertEquals(200, availBefore.status(), availBefore.rawBody());
        assertEquals(1, availBefore.json().get(0).path("rentalAvailableQuantity").asInt());

        ApiResp walkIn = request(
            "POST",
            "/v1/shops/" + shopA.shopId() + "/rental-orders/walk-in",
            shopA.ownerToken(),
            null,
            Map.of(
                "customerName", "Nguyễn Minh Anh",
                "customerPhone", "0909123456",
                "pickupAt", pickup.toString(),
                "returnDueAt", ret.toString(),
                "pickupMethod", "IN_STORE",
                "returnMethod", "IN_STORE",
                "advancePaidImmediately", true,
                "paymentMethod", "CASH",
                "items", List.of(Map.of("variantId", shopA.variantId(), "quantity", 1))
            )
        );
        assertEquals(201, walkIn.status(), walkIn.rawBody());
        String orderCode = walkIn.json().path("publicCode").asString();

        ApiResp availAfter = request(
            "POST",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/availability/check",
            null,
            AI_KEY,
            Map.of("variantIds", List.of(shopA.variantId()), "pickupAt", pickup.toString(), "returnDueAt", ret.toString())
        );
        assertEquals(200, availAfter.status(), availAfter.rawBody());
        assertEquals(0, availAfter.json().get(0).path("rentalAvailableQuantity").asInt(),
            "Booked rental unit must reduce sweep-line availability to 0");

        // 4. Fitting slots
        String tomorrow = LocalDate.now().plusDays(1).toString();
        ApiResp fittingResp = request(
            "GET",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/fitting-slots?date=" + tomorrow,
            null,
            AI_KEY,
            null
        );
        assertEquals(200, fittingResp.status(), fittingResp.rawBody());
        assertEquals(tomorrow, fittingResp.json().path("date").asString());

        // 5. Order lookup requires matching orderCode + phone
        ApiResp wrongPhone = request(
            "POST",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/orders/lookup",
            null,
            AI_KEY,
            Map.of("orderCode", orderCode, "phone", "0900000000")
        );
        assertEquals(404, wrongPhone.status(), "Mismatched phone must return 404");

        ApiResp matchOrder = request(
            "POST",
            "/v1/internal/ai/shops/" + shopA.shopId() + "/orders/lookup",
            null,
            AI_KEY,
            Map.of("orderCode", orderCode, "phone", "+84 909 123 456")
        );
        assertEquals(200, matchOrder.status(), matchOrder.rawBody());
        assertEquals(orderCode, matchOrder.json().path("orderCode").asString());
        assertEquals("RENTAL", matchOrder.json().path("orderType").asString());
        assertFalse(matchOrder.rawBody().contains("deliveryAddress"), "Lookup must return sanitized payload");

        // 6. Diagnostics (zero customer PII)
        ApiResp diagResp = request("GET", "/v1/internal/ai/shops/" + shopA.shopId() + "/diagnostics", null, AI_KEY, null);
        assertEquals(200, diagResp.status(), diagResp.rawBody());
        assertTrue(diagResp.json().path("openRentalOrdersCount").asInt() >= 1);
        assertFalse(diagResp.rawBody().contains("0909123456"), "Diagnostics must contain zero customer PII");
        assertFalse(diagResp.rawBody().contains("Minh Anh"), "Diagnostics must contain zero customer PII");
    }

    private ShopFixture createShopWithProduct(
        String suffix,
        String productTitle,
        String color,
        String size,
        int rentalQty,
        int saleQty,
        boolean published
    ) throws Exception {
        String email = "owner-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 6) + "@dipxinh.vn";
        String token = registerAndLogin(email, "Secret123456!", "Owner " + suffix);
        String slug = "shop-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 5);

        ApiResp shopResp = request(
            "POST",
            "/v1/shops",
            token,
            null,
            Map.of("name", "Shop " + suffix, "slug", slug)
        );
        assertEquals(201, shopResp.status(), shopResp.rawBody());
        String shopId = shopResp.json().path("id").asString();

        String[] pv = createProduct(token, shopId, productTitle, color, size, rentalQty, saleQty, published);
        return new ShopFixture(token, shopId, slug, pv[0], pv[1]);
    }

    private String[] createProduct(
        String token,
        String shopId,
        String title,
        String color,
        String size,
        int rentalQty,
        int saleQty,
        boolean published
    ) throws Exception {
        String sku = "SKU-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        ApiResp prodResp = request(
            "POST",
            "/v1/shops/" + shopId + "/products",
            token,
            null,
            Map.of(
                "sku", sku,
                "title", title,
                "description", "Chất liệu lụa cao cấp",
                "supportsRental", true,
                "supportsSale", true,
                "isPublished", published,
                "variants", List.of(Map.of(
                    "variantSku", sku + "-" + size,
                    "sizeLabel", size,
                    "colorLabel", color,
                    "rentalBasePrice", 500000,
                    "rentalBaseDays", 3,
                    "rentalExtraDayPrice", 100000,
                    "securityDepositAmount", 300000,
                    "salePrice", 1200000
                ))
            )
        );
        assertEquals(201, prodResp.status(), prodResp.rawBody());
        String productId = prodResp.json().path("id").asString();
        String variantId = prodResp.json().path("variants").get(0).path("id").asString();

        if (rentalQty > 0) {
            ApiResp rAdj = request(
                "POST",
                "/v1/shops/" + shopId + "/variants/" + variantId + "/rental-stock/adjust",
                token,
                null,
                Map.of("totalDelta", rentalQty, "maintenanceDelta", 0, "reason", "Seed")
            );
            assertEquals(200, rAdj.status(), rAdj.rawBody());
        }
        if (saleQty > 0) {
            ApiResp sAdj = request(
                "POST",
                "/v1/shops/" + shopId + "/variants/" + variantId + "/sale-stock/adjust",
                token,
                null,
                Map.of("quantityDelta", saleQty, "reason", "Seed")
            );
            assertEquals(200, sAdj.status(), sAdj.rawBody());
        }
        return new String[]{productId, variantId};
    }

    private String registerAndLogin(String email, String password, String displayName) throws Exception {
        ApiResp reg = request(
            "POST",
            "/v1/auth/register",
            null,
            null,
            Map.of("email", email, "password", password, "displayName", displayName)
        );
        assertTrue(reg.status() == 200 || reg.status() == 201, reg.rawBody());
        if (reg.json() != null && reg.json().hasNonNull("accessToken")) {
            return reg.json().get("accessToken").asString();
        }
        ApiResp login = request(
            "POST",
            "/v1/auth/login",
            null,
            null,
            Map.of("email", email, "password", password)
        );
        assertEquals(200, login.status(), login.rawBody());
        return login.json().get("accessToken").asString();
    }

    private ApiResp request(String method, String path, String bearerToken, String internalKey, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (internalKey != null) {
            builder.header("X-Internal-Service-Key", internalKey);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode json = null;
        if (resp.body() != null && !resp.body().isBlank()) {
            try {
                json = objectMapper.readTree(resp.body());
            } catch (Exception ignored) {
                // raw non-JSON body
            }
        }
        return new ApiResp(resp.statusCode(), json, resp.body());
    }
}
