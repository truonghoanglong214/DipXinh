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
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false",
        "app.security.platform-admin-emails=platform.admin.exp@dipxinh.vn"
    }
)
class PlatformAdminExpansionIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_platform_exp_it")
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

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void platformAdminExpansionEndToEndAndGuards() throws Exception {
        String adminToken = registerAndLogin("platform.admin.exp@dipxinh.vn", "Pass@12345", "Platform Admin");
        String ownerToken = registerAndLogin("owner.exp@dipxinh.vn", "Pass@12345", "Shop Owner");
        String suspendedOwnerToken = registerAndLogin("owner.susp@dipxinh.vn", "Pass@12345", "Suspended Owner");

        UUID adminId = jdbcTemplate.queryForObject(
            "SELECT id FROM app_users WHERE email = 'platform.admin.exp@dipxinh.vn'",
            UUID.class
        );
        UUID ownerId = jdbcTemplate.queryForObject(
            "SELECT id FROM app_users WHERE email = 'owner.exp@dipxinh.vn'",
            UUID.class
        );

        // Mark owner unverified in DB to test manual verification
        jdbcTemplate.update("UPDATE app_users SET email_verified_at = NULL WHERE id = ?", ownerId);

        // Create two shops
        UUID activeShopId = createShop(ownerToken, "shop-exp-active", "Shop Exp Active");
        UUID suspendedShopId = createShop(suspendedOwnerToken, "shop-exp-susp", "Shop Exp Suspended");

        // Suspend second shop
        HttpResponse<String> suspendRes = postJson(
            "/v1/platform/shops/" + suspendedShopId + "/status",
            adminToken,
            Map.of("status", "SUSPENDED")
        );
        assertEquals(200, suspendRes.statusCode());

        // 1. RBAC guard: non-admin receives 403 on all new endpoints
        assertEquals(403, get("/v1/platform/users", ownerToken).statusCode());
        assertEquals(403, postJson("/v1/platform/plans", ownerToken, Map.of(
            "code", "VIP_TEST", "name", "VIP", "staffLimit", 5, "productLimit", 50, "pricePerMonth", 100000, "isActive", true
        )).statusCode());
        assertEquals(403, postJson("/v1/platform/notifications/broadcast", ownerToken, Map.of(
            "targetScope", "ALL_ACTIVE_SHOPS", "title", "Hi", "message", "Msg"
        )).statusCode());
        assertEquals(403, postJson("/v1/platform/system/test-email", ownerToken, Map.of(
            "toEmail", "test@dipxinh.vn"
        )).statusCode());

        // 2. User management: list, verify email, self-lock rejected, lock/unlock & logout-all
        HttpResponse<String> usersRes = get("/v1/platform/users?query=owner.exp", adminToken);
        assertEquals(200, usersRes.statusCode());
        JsonNode usersArr = objectMapper.readTree(usersRes.body());
        assertEquals(1, usersArr.size());
        assertFalse(usersArr.get(0).get("emailVerified").asBoolean());
        assertTrue(usersArr.get(0).get("activeSessionCount").asLong() >= 1, "Users response: " + usersRes.body());

        HttpResponse<String> verifyRes = postJson("/v1/platform/users/" + ownerId + "/verify-email", adminToken, Map.of());
        assertEquals(200, verifyRes.statusCode());
        assertTrue(objectMapper.readTree(verifyRes.body()).get("emailVerified").asBoolean());

        HttpResponse<String> selfLockRes = postJson("/v1/platform/users/" + adminId + "/status", adminToken, Map.of(
            "status", "LOCKED", "reason", "Self test"
        ));
        assertEquals(400, selfLockRes.statusCode());

        HttpResponse<String> lockRes = postJson("/v1/platform/users/" + ownerId + "/status", adminToken, Map.of(
            "status", "LOCKED", "reason", "Spam check"
        ));
        assertEquals(200, lockRes.statusCode());
        JsonNode lockedNode = objectMapper.readTree(lockRes.body());
        assertEquals("LOCKED", lockedNode.get("status").asText());
        assertEquals(0, lockedNode.get("activeSessionCount").asLong());

        HttpResponse<String> unlockRes = postJson("/v1/platform/users/" + ownerId + "/status", adminToken, Map.of(
            "status", "ACTIVE", "reason", "Verified OK"
        ));
        assertEquals(200, unlockRes.statusCode());
        assertEquals("ACTIVE", objectMapper.readTree(unlockRes.body()).get("status").asText());

        // 3. Plans CRUD & Subscription extension
        HttpResponse<String> createPlanRes = postJson("/v1/platform/plans", adminToken, Map.of(
            "code", "PILOT_PRO",
            "name", "Pilot Pro",
            "staffLimit", 15,
            "productLimit", 300,
            "pricePerMonth", 499000,
            "isActive", true
        ));
        assertEquals(201, createPlanRes.statusCode());
        String createdPlanId = objectMapper.readTree(createPlanRes.body()).get("id").asText();

        HttpResponse<String> dupPlanRes = postJson("/v1/platform/plans", adminToken, Map.of(
            "code", "PILOT_PRO",
            "name", "Dup",
            "staffLimit", 5,
            "productLimit", 50,
            "pricePerMonth", 100000,
            "isActive", true
        ));
        assertEquals(409, dupPlanRes.statusCode());

        HttpResponse<String> updatePlanRes = putJson("/v1/platform/plans/" + createdPlanId, adminToken, Map.of(
            "name", "Pilot Pro Plus",
            "staffLimit", 20,
            "productLimit", 500,
            "pricePerMonth", 599000,
            "isActive", true
        ));
        assertEquals(200, updatePlanRes.statusCode());
        assertEquals(20, objectMapper.readTree(updatePlanRes.body()).get("staffLimit").asInt());

        Instant beforeExtend = jdbcTemplate.queryForObject(
            "SELECT ends_at FROM shop_subscriptions WHERE shop_id = ? ORDER BY created_at DESC LIMIT 1",
            Instant.class,
            activeShopId
        );
        HttpResponse<String> extendRes = postJson(
            "/v1/platform/shops/" + activeShopId + "/subscription/extend",
            adminToken,
            Map.of("addMonths", 3, "status", "ACTIVE", "reason", "Pilot 3 months")
        );
        assertEquals(200, extendRes.statusCode());
        JsonNode extendedShop = objectMapper.readTree(extendRes.body());
        assertEquals("ACTIVE", extendedShop.get("subscriptionStatus").asText());
        Instant afterExtend = Instant.parse(extendedShop.get("subscriptionEndsAt").asText());
        assertTrue(afterExtend.isAfter(beforeExtend));

        // 4. Broadcast & Test Email
        HttpResponse<String> broadcastRes = postJson("/v1/platform/notifications/broadcast", adminToken, Map.of(
            "targetScope", "ALL_ACTIVE_SHOPS",
            "title", "Bảo trì định kỳ",
            "message", "Hệ thống bảo trì lúc 23:00."
        ));
        assertEquals(200, broadcastRes.statusCode());
        JsonNode broadcastNode = objectMapper.readTree(broadcastRes.body());
        assertEquals(1, broadcastNode.get("shopCount").asInt());
        assertEquals(1, broadcastNode.get("recipientCount").asInt());

        Integer suspNotifs = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM notifications WHERE shop_id = ? AND template_code = 'PLATFORM_ANNOUNCEMENT'",
            Integer.class,
            suspendedShopId
        );
        assertEquals(0, suspNotifs);

        HttpResponse<String> testEmailRes = postJson("/v1/platform/system/test-email", adminToken, Map.of(
            "toEmail", "qa@dipxinh.vn"
        ));
        assertEquals(200, testEmailRes.statusCode());
        String outboxId = objectMapper.readTree(testEmailRes.body()).get("outboxEventId").asText();
        String eventType = jdbcTemplate.queryForObject(
            "SELECT event_type FROM outbox_events WHERE id = ?",
            String.class,
            UUID.fromString(outboxId)
        );
        assertEquals("PLATFORM_TEST_EMAIL", eventType);
    }

    private String registerAndLogin(String email, String password, String displayName) throws Exception {
        postJson("/v1/auth/register", null, Map.of(
            "email", email,
            "password", password,
            "displayName", displayName
        ));
        HttpResponse<String> loginRes = postJson("/v1/auth/login", null, Map.of(
            "email", email,
            "password", password
        ));
        assertEquals(200, loginRes.statusCode(), "Login failed for " + email + ": " + loginRes.body());
        return objectMapper.readTree(loginRes.body()).get("accessToken").asText();
    }

    private UUID createShop(String token, String slug, String name) throws Exception {
        HttpResponse<String> res = postJson("/v1/shops", token, Map.of(
            "slug", slug,
            "name", name,
            "phone", "0909123456",
            "address", "123 Lê Lợi"
        ));
        assertEquals(201, res.statusCode(), "Create shop failed: " + res.body());
        return UUID.fromString(objectMapper.readTree(res.body()).get("id").asText());
    }

    private HttpResponse<String> get(String path, String bearerToken) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .GET();
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String bearerToken, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> putJson(String path, String bearerToken, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
