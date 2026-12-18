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
        "app.mail.require-email-verification=false",
        "app.security.platform-admin-emails=platform.admin.it@dipxinh.vn"
    }
)
class DashboardReportingIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_reporting_it")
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

    private record ShopFixture(String ownerToken, String shopId, String shopSlug, String variantId) {}

    @Test
    void shouldSeparateDepositFromRevenueAndSplitPaymentMethodsAndNeutralizeCsv() throws Exception {
        ShopFixture shop = createShopWithVariant("rep1", 3, 5);
        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant ret = Instant.now().plus(3, ChronoUnit.DAYS);

        // 1. Walk-in rental with formula-injection customer name, paid in BANK_TRANSFER
        // Variant: rentalBasePrice = 800,000; deposit = 500,000; salePrice = 1,500,000
        String walkInBody = objectMapper.writeValueAsString(Map.of(
            "customerName", "=CMD('calc')",
            "customerPhone", "0908000001",
            "pickupAt", pickup.toString(),
            "returnDueAt", ret.toString(),
            "pickupMethod", "IN_STORE",
            "returnMethod", "IN_STORE",
            "advancePaidImmediately", true,
            "paymentMethod", "BANK_TRANSFER",
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));
        ApiResp rentalCreated = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/walk-in",
            walkInBody,
            shop.ownerToken(),
            Map.of("Idempotency-Key", "rep1-walkin-" + System.nanoTime())
        );
        assertEquals(201, rentalCreated.status());
        String rentalOrderId = rentalCreated.json().path("id").asString();

        // Handover: remaining rental balance + 500,000 security deposit via BANK_TRANSFER
        ApiResp handover = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + rentalOrderId + "/handover",
            objectMapper.writeValueAsString(Map.of(
                "paymentMethod", "BANK_TRANSFER",
                "depositCollected", 500000,
                "accessoriesChecklist", List.of()
            )),
            shop.ownerToken(),
            Map.of("Idempotency-Key", "rep1-ho-" + System.nanoTime())
        );
        assertEquals(200, handover.status());

        // Return & Settle: lateFee = 100,000 -> depositRefunded = 400,000 via CASH
        ApiResp settle = postJson(
            "/v1/shops/" + shop.shopId() + "/rental-orders/" + rentalOrderId + "/return-and-settle",
            objectMapper.writeValueAsString(Map.of(
                "lateFee", 100000,
                "damageFee", 0,
                "refundMethod", "CASH",
                "accessoriesChecklist", List.of()
            )),
            shop.ownerToken(),
            Map.of("Idempotency-Key", "rep1-ret-" + System.nanoTime())
        );
        assertEquals(200, settle.status());

        // 2. POS Sale order: 1 unit * 1,500,000 via CASH
        String posBody = objectMapper.writeValueAsString(Map.of(
            "customerName", "Khách Mua Tại Quầy",
            "customerPhone", "0908000002",
            "pickupMethod", "IN_STORE",
            "paymentMethod", "CASH",
            "markCompleted", true,
            "items", List.of(Map.of("variantId", shop.variantId(), "quantity", 1))
        ));
        ApiResp posResp = postJson(
            "/v1/shops/" + shop.shopId() + "/sale-orders/pos",
            posBody,
            shop.ownerToken(),
            Map.of("Idempotency-Key", "rep1-pos-" + System.nanoTime())
        );
        assertEquals(200, posResp.status());

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        String analyticsPath = "/v1/shops/" + shop.shopId()
            + "/reports/analytics?from=" + today + "&to=" + today + "&granularity=DAY";
        ApiResp analytics = getJson(analyticsPath, shop.ownerToken());
        assertEquals(200, analytics.status());

        JsonNode kpis = analytics.json().path("kpis");
        // rentalRevenue = 800,000 + 100,000 (lateFee) = 900,000 (NO 500k deposit!)
        assertEquals(0, new BigDecimal("900000.00").compareTo(kpis.path("rentalRevenue").decimalValue()));
        assertEquals(0, new BigDecimal("1500000.00").compareTo(kpis.path("saleRevenue").decimalValue()));
        assertEquals(0, new BigDecimal("2400000.00").compareTo(kpis.path("totalRevenue").decimalValue()));

        // cashIn = 800,000 (rental) + 500,000 (deposit) + 1,500,000 (sale) = 2,800,000
        // cashOut = 400,000 (deposit refund)
        assertEquals(0, new BigDecimal("2800000.00").compareTo(kpis.path("cashIn").decimalValue()));
        assertEquals(0, new BigDecimal("400000.00").compareTo(kpis.path("cashOut").decimalValue()));
        assertEquals(0, new BigDecimal("2400000.00").compareTo(kpis.path("netCashflow").decimalValue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(kpis.path("heldDeposits").decimalValue()));

        // Empty previous period -> deltaPercent MUST be null
        assertTrue(kpis.path("totalRevenueDeltaPercent").isNull());
        assertTrue(kpis.path("ordersDeltaPercent").isNull());

        // Payment method split: BANK_TRANSFER (1,300,000 in / 0 out), CASH (1,500,000 in / 400,000 out)
        JsonNode methods = analytics.json().path("byPaymentMethod");
        BigDecimal bankIn = BigDecimal.ZERO;
        BigDecimal cashIn = BigDecimal.ZERO;
        BigDecimal cashOut = BigDecimal.ZERO;
        for (JsonNode m : methods) {
            if ("BANK_TRANSFER".equals(m.path("method").asString())) {
                bankIn = m.path("cashIn").decimalValue();
            } else if ("CASH".equals(m.path("method").asString())) {
                cashIn = m.path("cashIn").decimalValue();
                cashOut = m.path("cashOut").decimalValue();
            }
        }
        assertEquals(0, new BigDecimal("1300000.00").compareTo(bankIn));
        assertEquals(0, new BigDecimal("1500000.00").compareTo(cashIn));
        assertEquals(0, new BigDecimal("400000.00").compareTo(cashOut));

        // 3. Cashflow ledger JSON & CSV export with UTF-8 BOM + formula injection neutralization
        ApiResp ledger = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/cashflow-ledger?from=" + today + "&to=" + today,
            shop.ownerToken()
        );
        assertEquals(200, ledger.status());
        assertTrue(ledger.json().path("totalElements").asLong() >= 4);

        ApiResp csvResp = getRaw(
            "/v1/shops/" + shop.shopId() + "/reports/cashflow-ledger/export?from=" + today + "&to=" + today,
            shop.ownerToken()
        );
        assertEquals(200, csvResp.status());
        assertTrue(csvResp.rawBody().startsWith("\uFEFF"), "CSV export must start with UTF-8 BOM");
        assertTrue(csvResp.rawBody().contains("\"'=CMD('calc')\""), "Formula-like cell must be escaped with leading apostrophe");
    }

    @Test
    void shouldRejectInvalidDateRangesAndEnforceRbacIsolation() throws Exception {
        ShopFixture shop = createShopWithVariant("rep2", 1, 1);

        // 1. from > to -> 400 INVALID_DATE_RANGE
        ApiResp reversedRange = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/analytics?from=2026-12-20&to=2026-12-01",
            shop.ownerToken()
        );
        assertEquals(400, reversedRange.status());
        assertEquals("INVALID_DATE_RANGE", reversedRange.json().path("code").asString());

        // 2. > 366 days -> 400 INVALID_DATE_RANGE
        ApiResp tooLongRange = getJson(
            "/v1/shops/" + shop.shopId() + "/reports/analytics?from=2025-01-01&to=2026-12-31",
            shop.ownerToken()
        );
        assertEquals(400, tooLongRange.status());
        assertEquals("INVALID_DATE_RANGE", tooLongRange.json().path("code").asString());

        // 3. Shop Owner calling /v1/platform/reports/overview -> 403
        ApiResp ownerToPlatform = getJson("/v1/platform/reports/overview", shop.ownerToken());
        assertEquals(403, ownerToPlatform.status());

        // 4. STAFF user calling /reports/analytics or /cashflow-ledger -> 403
        String staffEmail = "rep2_staff_" + System.nanoTime() + "@dipxinh.vn";
        String staffToken = registerAndLogin(staffEmail);
        UUID staffUserId = jdbcTemplate.queryForObject(
            "SELECT id FROM app_users WHERE email = ?",
            UUID.class,
            staffEmail
        );
        UUID staffRoleId = jdbcTemplate.queryForObject(
            "SELECT id FROM shop_roles WHERE shop_id = ?::uuid AND code = 'STAFF'",
            UUID.class,
            shop.shopId()
        );
        jdbcTemplate.update(
            "INSERT INTO shop_memberships (shop_id, user_id, role_id, status) VALUES (?::uuid, ?, ?, 'ACTIVE')",
            shop.shopId(), staffUserId, staffRoleId
        );

        assertEquals(403, getJson("/v1/shops/" + shop.shopId() + "/reports/analytics", staffToken).status());
        assertEquals(403, getJson("/v1/shops/" + shop.shopId() + "/reports/cashflow-ledger", staffToken).status());
    }

    @Test
    void shouldReturnPlatformOverviewAndSwitchShopPlanWithAuditLog() throws Exception {
        ShopFixture shop = createShopWithVariant("rep3", 1, 1);
        String adminToken = registerAndLogin("platform.admin.it@dipxinh.vn");

        // 1. Platform overview
        ApiResp overview = getJson("/v1/platform/reports/overview", adminToken);
        assertEquals(200, overview.status());
        assertTrue(overview.json().path("kpis").path("totalShops").asLong() >= 1);
        assertFalse(overview.json().path("planDistribution").isEmpty());

        // 2. List available plans & switch shop plan
        ApiResp plansResp = getJson("/v1/platform/plans", adminToken);
        assertEquals(200, plansResp.status());
        assertFalse(plansResp.json().isEmpty());

        String targetPlanCode = "PRO";
        boolean hasPro = false;
        for (JsonNode p : plansResp.json()) {
            if ("PRO".equals(p.path("code").asString())) {
                hasPro = true;
                break;
            }
        }
        if (!hasPro) {
            targetPlanCode = plansResp.json().get(0).path("code").asString();
        }

        ApiResp switchPlan = postJson(
            "/v1/platform/shops/" + shop.shopId() + "/plan",
            objectMapper.writeValueAsString(Map.of("planCode", targetPlanCode, "reason", "IT upgrade")),
            adminToken,
            Map.of()
        );
        assertEquals(200, switchPlan.status());
        assertEquals(targetPlanCode, switchPlan.json().path("planCode").asString());

        // 3. Audit log recorded
        ApiResp logsResp = getJson("/v1/platform/system/audit-logs?limit=20", adminToken);
        assertEquals(200, logsResp.status());
        boolean foundAudit = false;
        for (JsonNode item : logsResp.json()) {
            if ("PLATFORM_CHANGE_PLAN".equals(item.path("action").asString())
                && shop.shopId().equals(item.path("shopId").asString())) {
                foundAudit = true;
                break;
            }
        }
        assertTrue(foundAudit, "Audit log must record PLATFORM_CHANGE_PLAN for shop");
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
        postJson(
            "/v1/auth/register",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123", "displayName", "IT User")),
            null,
            Map.of()
        );
        ApiResp login = postJson(
            "/v1/auth/login",
            objectMapper.writeValueAsString(Map.of("email", email, "password", "Password@123")),
            null,
            Map.of()
        );
        assertEquals(200, login.status());
        return login.json().path("accessToken").asString();
    }

    private ApiResp getJson(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .GET()
            .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return parseResp(resp);
    }

    private ApiResp getRaw(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new ApiResp(resp.statusCode(), objectMapper.createObjectNode(), resp.body());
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
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return parseResp(resp);
    }

    private ApiResp parseResp(HttpResponse<String> resp) {
        JsonNode node = objectMapper.createObjectNode();
        if (resp.body() != null && !resp.body().isBlank()) {
            try {
                node = objectMapper.readTree(resp.body());
            } catch (Exception ignored) {
                // Keep empty node
            }
        }
        return new ApiResp(resp.statusCode(), node, resp.body());
    }
}
