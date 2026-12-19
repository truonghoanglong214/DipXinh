package com.dipxinh;

import com.dipxinh.support.internal.application.dto.AiClientDtos;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.application.service.AiTicketTriageWorker;
import com.dipxinh.support.internal.domain.AiTriageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false",
        "app.security.platform-admin-emails=platform.support.it@dipxinh.vn",
        "app.ai.enabled=true"
    }
)
class SupportTicketAndInsightsIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_support_it")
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
    AiTicketTriageWorker triageWorker;

    @MockitoBean
    AiServicePort aiServicePort;

    private final HttpClient http = HttpClient.newBuilder().build();

    private record ApiResp(int status, JsonNode json, String rawBody) {}

    @BeforeEach
    void resetMocks() {
        reset(aiServicePort);
        when(aiServicePort.isEnabled()).thenReturn(true);
    }

    @Test
    void shouldEnforceRoleAndAllowSuspendedShopAndHideInternalNotesAndRunTriageWorker() throws Exception {
        String ownerToken = registerAndLogin("owner-sup-" + shortId() + "@dipxinh.vn", "Secret123456!", "Owner Sup");
        String staffEmail = "staff-sup-" + shortId() + "@dipxinh.vn";
        String staffToken = registerAndLogin(staffEmail, "Secret123456!", "Staff Sup");
        String adminToken = registerOrLoginAdmin("platform.support.it@dipxinh.vn", "AdminSecret123!");

        ApiResp shopResp = request("POST", "/v1/shops", ownerToken, Map.of("name", "Shop Sup", "slug", "shop-sup-" + shortId()));
        assertEquals(201, shopResp.status(), shopResp.rawBody());
        String shopId = shopResp.json().path("id").asString();

        // Add STAFF member directly
        UUID staffUserId = jdbcTemplate.queryForObject(
            "SELECT id FROM app_users WHERE email = ?", UUID.class, staffEmail
        );
        UUID staffRoleId = jdbcTemplate.queryForObject(
            "SELECT id FROM shop_roles WHERE shop_id = ? AND code = 'STAFF'", UUID.class, UUID.fromString(shopId)
        );
        jdbcTemplate.update(
            "INSERT INTO shop_memberships (id, shop_id, user_id, role_id, status, joined_at) VALUES (?, ?, ?, ?, 'ACTIVE', now())",
            UUID.randomUUID(), UUID.fromString(shopId), staffUserId, staffRoleId
        );

        // STAFF gets 403 creating support ticket
        ApiResp staffDenied = request(
            "POST",
            "/v1/shops/" + shopId + "/support-tickets",
            staffToken,
            Map.of(
                "category", "BUG_SYSTEM",
                "priority", "HIGH",
                "subject", "Nhân viên thử gửi lỗi",
                "description", "Không được phép gửi ticket hệ thống"
            )
        );
        assertEquals(403, staffDenied.status(), staffDenied.rawBody());

        // Suspend shop — OWNER must STILL be able to create ticket to reach Platform Admin
        jdbcTemplate.update("UPDATE shops SET status = 'SUSPENDED' WHERE id = ?", UUID.fromString(shopId));

        ApiResp created = request(
            "POST",
            "/v1/shops/" + shopId + "/support-tickets",
            ownerToken,
            Map.of(
                "category", "ACCOUNT_ACCESS",
                "priority", "URGENT",
                "subject", "Shop bị khóa cần mở lại",
                "description", "Shop đã đóng phí gia hạn nhờ admin kiểm tra",
                "pageUrl", "/dashboard/shop-sup/settings"
            )
        );
        assertEquals(201, created.status(), created.rawBody());
        String ticketId = created.json().path("id").asString();
        assertEquals("OPEN", created.json().path("status").asString());
        assertEquals("PENDING", created.json().path("aiTriageStatus").asString());

        // Worker failure schedules retry without breaking ticket
        when(aiServicePort.triageTicket(any())).thenThrow(new RuntimeException("AI timeout"));
        triageWorker.processPendingBatch();
        String statusAfterFail = jdbcTemplate.queryForObject(
            "SELECT ai_triage_status FROM support_tickets WHERE id = ?", String.class, UUID.fromString(ticketId)
        );
        Integer attemptsAfterFail = jdbcTemplate.queryForObject(
            "SELECT ai_triage_attempts FROM support_tickets WHERE id = ?", Integer.class, UUID.fromString(ticketId)
        );
        assertEquals("PENDING", statusAfterFail);
        assertEquals(1, attemptsAfterFail);

        // Force next attempt due & mock success
        jdbcTemplate.update(
            "UPDATE support_tickets SET ai_triage_next_attempt_at = ? WHERE id = ?",
            java.sql.Timestamp.from(Instant.now().minusSeconds(5)),
            UUID.fromString(ticketId)
        );
        reset(aiServicePort);
        when(aiServicePort.isEnabled()).thenReturn(true);
        when(aiServicePort.triageTicket(any())).thenReturn(new AiTriageResult(
            "URGENT", "BILLING_SAAS", "Shop bị tạm khóa cần xác nhận thanh toán", "Hết hạn gói", "Chào shop, admin đang kiểm tra gia hạn ạ.", 0.94, "gemini-2.5-flash"
        ));
        triageWorker.processPendingBatch();

        // Platform Admin sees AI triage result
        ApiResp adminDetail = request("GET", "/v1/platform/support-tickets/" + ticketId, adminToken, null);
        assertEquals(200, adminDetail.status(), adminDetail.rawBody());
        assertEquals("COMPLETED", adminDetail.json().path("aiTriageStatus").asString());
        assertEquals("URGENT", adminDetail.json().path("aiTriageResult").path("suggestedPriority").asString());

        // Platform Admin adds internal note (MUST be hidden from shop!)
        ApiResp internalNote = request(
            "POST",
            "/v1/platform/support-tickets/" + ticketId + "/messages",
            adminToken,
            Map.of("body", "INTERNAL_SECRET_CHECK_BANK", "isInternalNote", true)
        );
        assertEquals(201, internalNote.status(), internalNote.rawBody());

        // Platform Admin adds public reply -> OPEN -> WAITING_SHOP + IN_APP notification
        ApiResp publicReply = request(
            "POST",
            "/v1/platform/support-tickets/" + ticketId + "/messages",
            adminToken,
            Map.of("body", "Admin đã nhận yêu cầu và đang đối soát.", "isInternalNote", false)
        );
        assertEquals(201, publicReply.status(), publicReply.rawBody());

        ApiResp shopDetail = request("GET", "/v1/shops/" + shopId + "/support-tickets/" + ticketId, ownerToken, null);
        assertEquals(200, shopDetail.status(), shopDetail.rawBody());
        assertEquals("WAITING_SHOP", shopDetail.json().path("status").asString());
        assertFalse(shopDetail.rawBody().contains("INTERNAL_SECRET_CHECK_BANK"), "Internal note MUST NEVER leak to shop");
        assertTrue(shopDetail.rawBody().contains("Admin đã nhận yêu cầu"), "Public reply must be visible to shop");

        Integer notifCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM notifications WHERE shop_id = ? AND template_code = 'SUPPORT_TICKET_REPLIED'",
            Integer.class,
            UUID.fromString(shopId)
        );
        assertTrue(notifCount != null && notifCount >= 1, "Shop must receive IN_APP notification on public admin reply");

        // Admin still sees both messages (internal note + public reply)
        ApiResp adminDetailAfter = request("GET", "/v1/platform/support-tickets/" + ticketId, adminToken, null);
        assertTrue(adminDetailAfter.rawBody().contains("INTERNAL_SECRET_CHECK_BANK"));
    }

    @Test
    void shouldGenerateShopAiInsightsAndGracefullyReturn503WhenDisabled() throws Exception {
        String ownerToken = registerAndLogin("owner-ins-" + shortId() + "@dipxinh.vn", "Secret123456!", "Owner Ins");
        ApiResp shopResp = request("POST", "/v1/shops", ownerToken, Map.of("name", "Shop Ins", "slug", "shop-ins-" + shortId()));
        assertEquals(201, shopResp.status(), shopResp.rawBody());
        String shopId = shopResp.json().path("id").asString();

        when(aiServicePort.generateShopInsights(any())).thenReturn(new AiClientDtos.ShopInsightsResult(
            "Doanh thu ổn định kỳ đầu",
            List.of("Chưa có đơn quá hạn cọc"),
            List.of("Cần đẩy thêm đơn thuê"),
            List.of("Chạy khuyến mãi cuối tuần"),
            "gemini-2.5-flash"
        ));

        ApiResp okResp = request(
            "POST",
            "/v1/shops/" + shopId + "/reports/ai-insights?from=2026-12-01&to=2026-12-19",
            ownerToken,
            null
        );
        assertEquals(200, okResp.status(), okResp.rawBody());
        assertEquals("Doanh thu ổn định kỳ đầu", okResp.json().path("headline").asString());

        when(aiServicePort.isEnabled()).thenReturn(false);
        ApiResp downResp = request(
            "POST",
            "/v1/shops/" + shopId + "/reports/ai-insights?from=2026-12-01&to=2026-12-19",
            ownerToken,
            null
        );
        assertEquals(503, downResp.status(), downResp.rawBody());
        assertEquals("AI_SERVICE_UNAVAILABLE", downResp.json().path("code").asString());
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 6);
    }

    private String registerOrLoginAdmin(String email, String password) throws Exception {
        Integer exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_users WHERE email = ?", Integer.class, email);
        if (exists != null && exists > 0) {
            ApiResp login = request("POST", "/v1/auth/login", null, Map.of("email", email, "password", password));
            assertEquals(200, login.status(), login.rawBody());
            return login.json().get("accessToken").asString();
        }
        return registerAndLogin(email, password, "Platform Admin");
    }

    private String registerAndLogin(String email, String password, String displayName) throws Exception {
        ApiResp reg = request("POST", "/v1/auth/register", null, Map.of("email", email, "password", password, "displayName", displayName));
        assertTrue(reg.status() == 200 || reg.status() == 201, reg.rawBody());
        if (reg.json() != null && reg.json().hasNonNull("accessToken")) {
            return reg.json().get("accessToken").asString();
        }
        ApiResp login = request("POST", "/v1/auth/login", null, Map.of("email", email, "password", password));
        assertEquals(200, login.status(), login.rawBody());
        return login.json().get("accessToken").asString();
    }

    private ApiResp request(String method, String path, String bearerToken, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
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
            }
        }
        return new ApiResp(resp.statusCode(), json, resp.body());
    }
}
