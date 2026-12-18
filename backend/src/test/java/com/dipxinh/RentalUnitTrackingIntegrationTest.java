package com.dipxinh;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false"
    }
)
class RentalUnitTrackingIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_unit_it")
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

    private final HttpClient http = HttpClient.newBuilder().build();

    private record ApiResp(int status, JsonNode json, String rawBody) {}

    private record ShopFixture(String ownerToken, String shopId, String shopSlug, String productId, String variantId) {}

    @Test
    void shouldTrackUnitsOnHandoverReturnCleaningMaintenanceAndPreventDoubleAssignment() throws Exception {
        ShopFixture shop = createShopWithVariant("unit1", 3);

        // 1. Verify 3 physical units were auto-created in READY state
        ApiResp unitsResp = getJson("/v1/shops/" + shop.shopId() + "/rental-units?variantId=" + shop.variantId(), shop.ownerToken());
        assertEquals(200, unitsResp.status());
        assertEquals(3, unitsResp.json().size());
        String unit1Id = unitsResp.json().get(0).path("id").asString();
        String unit2Id = unitsResp.json().get(1).path("id").asString();
        assertEquals("READY", unitsResp.json().get(0).path("physicalCondition").asString());

        // 2. Create 2 separate confirmed walk-in orders
        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(3, ChronoUnit.DAYS);
        String order1Id = createConfirmedWalkIn(shop, "Khách A", "0901111111", pickup, ret);
        String order2Id = createConfirmedWalkIn(shop, "Khách B", "0902222222", pickup, ret);

        // 3. Concurrent handover attempting to assign unit1Id to BOTH orders -> 1 OK (200), 1 Conflict (409)
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> tasks = List.of(
            () -> {
                ready.countDown();
                start.await();
                return handoverOrderWithUnit(shop, order1Id, unit1Id).status();
            },
            () -> {
                ready.countDown();
                start.await();
                return handoverOrderWithUnit(shop, order2Id, unit1Id).status();
            }
        );
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> t : tasks) {
            futures.add(pool.submit(t));
        }
        ready.await();
        start.countDown();
        int s1 = futures.get(0).get();
        int s2 = futures.get(1).get();
        pool.shutdown();

        assertTrue((s1 == 200 && s2 == 409) || (s1 == 409 && s2 == 200),
            "Expected exactly one 200 and one 409, got: " + s1 + " and " + s2);

        String handedOverOrderId = s1 == 200 ? order1Id : order2Id;
        String remainingOrderId = s1 == 200 ? order2Id : order1Id;

        // 4. Attempting to put OUT unit1Id into MAINTENANCE or retire it must return 409 UNIT_CURRENTLY_RENTED
        ApiResp maintWhileOut = patchJson(
            "/v1/shops/" + shop.shopId() + "/rental-units/" + unit1Id + "/condition",
            objectMapper.writeValueAsString(Map.of("physicalCondition", "MAINTENANCE")),
            shop.ownerToken()
        );
        assertEquals(409, maintWhileOut.status());

        ApiResp retireWhileOut = deleteJson(
            "/v1/shops/" + shop.shopId() + "/rental-units/" + unit1Id,
            shop.ownerToken()
        );
        assertEquals(409, retireWhileOut.status());

        // 5. Handover remainingOrderId with unit2Id
        assertEquals(200, handoverOrderWithUnit(shop, remainingOrderId, unit2Id).status());

        // 6. Return handedOverOrderId (unit1 -> CLEANING default) and remainingOrderId (unit2 -> MAINTENANCE)
        ApiResp ret1 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + handedOverOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of("lateFee", 0, "damageFee", 0)),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, ret1.status());

        ApiResp ret2 = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + remainingOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 0,
                "damageFee", 100000,
                "unitOutcomes", List.of(Map.of("rentalUnitId", unit2Id, "returnCondition", "MAINTENANCE", "notes", "Rách nhẹ"))
            )),
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, ret2.status());

        // Verify inventory rental_stock synced quantityMaintenance = 1 (unit2) and usableQuantity = 2
        ApiResp invResp = getJson("/v1/shops/" + shop.shopId() + "/inventory", shop.ownerToken());
        assertEquals(200, invResp.status());
        JsonNode rs = invResp.json().get(0).path("rentalStock");
        assertEquals(3, rs.path("quantityTotal").asInt());
        assertEquals(1, rs.path("quantityMaintenance").asInt());
        assertEquals(2, rs.path("usableQuantity").asInt());

        // 7. Mark unit1 READY from CLEANING
        ApiResp markReady = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-units/" + unit1Id + "/mark-ready",
            "{}",
            shop.ownerToken(),
            Map.of()
        );
        assertEquals(200, markReady.status());
        assertEquals("READY", markReady.json().path("physicalCondition").asString());

        // 8. Verify unit schedule & storefront calendar endpoints work
        ApiResp schedResp = getJson("/v1/shops/" + shop.shopId() + "/rental-units/schedule", shop.ownerToken());
        assertEquals(200, schedResp.status());
        assertEquals(3, schedResp.json().path("units").size());

        ApiResp calResp = getJson(
            "/v1/storefront/shops/" + shop.shopSlug() + "/products/" + shop.productId() + "/rental-calendar",
            null
        );
        assertEquals(200, calResp.status());
        assertEquals(14, calResp.json().path("variants").get(0).path("days").size());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String createConfirmedWalkIn(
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
        assertEquals(201, resp.status());
        return resp.json().path("id").asString();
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

    private ApiResp patchJson(String path, String body, String token) throws Exception {
        return sendJson("PATCH", path, body, token, Map.of());
    }

    private ApiResp deleteJson(String path, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).DELETE();
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode node = r.body().isBlank() ? objectMapper.nullNode() : objectMapper.readTree(r.body());
        return new ApiResp(r.statusCode(), node, r.body());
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
