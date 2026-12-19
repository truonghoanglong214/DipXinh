package com.dipxinh;

import com.dipxinh.support.internal.application.dto.AiClientDtos;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.mail.require-email-verification=false",
        "app.ai.enabled=false"
    }
)
class StorefrontChatIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("dipxinh_chat_it")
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

    @MockitoBean
    AiServicePort aiServicePort;

    private final HttpClient http = HttpClient.newBuilder().build();

    private record ApiResp(int status, JsonNode json, String rawBody) {}

    private record ShopFixture(String ownerToken, String shopId, String shopSlug) {}

    @BeforeEach
    void resetMocks() {
        reset(aiServicePort);
        when(aiServicePort.isEnabled()).thenReturn(false);
    }

    @Test
    void shouldSupportGuestChatIsolationContactLinkingAndStaffHandoff() throws Exception {
        ShopFixture shopA = createShop("chata");
        ShopFixture shopB = createShop("chatb");

        // 1. Guest creates conversation in shopA
        ApiResp created = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations",
            null,
            null,
            Map.of("guestName", "Chị Lan")
        );
        assertEquals(201, created.status(), created.rawBody());
        String conversationId = created.json().path("conversation").path("id").asString();
        String visitorToken = created.json().path("visitorToken").asString();
        assertFalse(visitorToken.isBlank(), "Guest conversation must issue visitorToken");
        assertEquals("AI_ACTIVE", created.json().path("conversation").path("aiMode").asString());

        // 2. Wrong visitorToken or cross-shop slug must be rejected
        ApiResp noToken = request(
            "GET",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conversationId + "/messages",
            null,
            null,
            null
        );
        assertTrue(noToken.status() == 401 || noToken.status() == 403, "Missing token status: " + noToken.status());

        ApiResp wrongToken = request(
            "GET",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conversationId + "/messages",
            null,
            "invalid-visitor-token-123",
            null
        );
        assertTrue(wrongToken.status() == 403 || wrongToken.status() == 404, "Wrong token status: " + wrongToken.status());

        ApiResp crossShop = request(
            "GET",
            "/v1/storefront/shops/" + shopB.shopSlug() + "/chat/conversations/" + conversationId + "/messages",
            null,
            visitorToken,
            null
        );
        assertEquals(404, crossShop.status(), "Cross-shop conversation lookup must return 404");

        // 3. Guest sends message with valid X-Visitor-Token
        ApiResp guestMsg = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conversationId + "/messages",
            null,
            visitorToken,
            Map.of("body", "Mình cần tìm áo dài trắng đi tiệc cưới cuối tuần", "attachments", List.of())
        );
        assertEquals(201, guestMsg.status(), guestMsg.rawBody());
        assertEquals("CUSTOMER", guestMsg.json().path("senderType").asString());

        // 4. Guest links contact -> normalizes & creates customer_profiles
        ApiResp contactResp = request(
            "PATCH",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conversationId + "/contact",
            null,
            visitorToken,
            Map.of("guestName", "Nguyễn Thị Lan", "guestPhone", "+84 912 345 678")
        );
        assertEquals(200, contactResp.status(), contactResp.rawBody());
        assertFalse(contactResp.json().path("customerProfileId").isNull(), "Must link customer_profiles");

        // 5. Shop staff lists inbox, sees unread=1, replies -> auto switches to HUMAN_HANDOFF
        ApiResp inbox = request(
            "GET",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations?filter=UNREAD",
            shopA.ownerToken(),
            null,
            null
        );
        assertEquals(200, inbox.status(), inbox.rawBody());
        assertEquals(1, inbox.json().size());
        assertEquals(1, inbox.json().get(0).path("unreadForShop").asInt());

        ApiResp staffReply = request(
            "POST",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations/" + conversationId + "/messages",
            shopA.ownerToken(),
            null,
            Map.of("body", "Chào chị Lan, shop đang có sẵn 3 mẫu lụa trắng size M ạ!")
        );
        assertEquals(201, staffReply.status(), staffReply.rawBody());
        assertEquals("SHOP_STAFF", staffReply.json().path("senderType").asString());

        // Verify conversation transitioned to HUMAN_HANDOFF and unreadForShop=0, unreadForCustomer>=1
        ApiResp inboxAfter = request(
            "GET",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations?filter=HANDOFF",
            shopA.ownerToken(),
            null,
            null
        );
        assertEquals(200, inboxAfter.status(), inboxAfter.rawBody());
        assertEquals(1, inboxAfter.json().size());
        assertEquals("HUMAN_HANDOFF", inboxAfter.json().get(0).path("aiMode").asString());
        assertEquals(0, inboxAfter.json().get(0).path("unreadForShop").asInt());
        assertTrue(inboxAfter.json().get(0).path("unreadForCustomer").asInt() >= 1);

        // Guest reads messages -> sees both CUSTOMER & SHOP_STAFF
        ApiResp msgs = request(
            "GET",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conversationId + "/messages",
            null,
            visitorToken,
            null
        );
        assertEquals(200, msgs.status(), msgs.rawBody());
        assertEquals(2, msgs.json().size());

        // Shop resolves conversation and re-enables AI
        ApiResp modeResp = request(
            "PATCH",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations/" + conversationId + "/ai-mode",
            shopA.ownerToken(),
            null,
            Map.of("aiMode", "AI_ACTIVE")
        );
        assertEquals(200, modeResp.status(), modeResp.rawBody());
        assertEquals("AI_ACTIVE", modeResp.json().path("aiMode").asString());

        ApiResp statusResp = request(
            "PATCH",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations/" + conversationId + "/status",
            shopA.ownerToken(),
            null,
            Map.of("status", "RESOLVED")
        );
        assertEquals(200, statusResp.status(), statusResp.rawBody());
        assertEquals("RESOLVED", statusResp.json().path("status").asString());
    }

    @Test
    void shouldTriggerAiStylistFilterForeignCardsRespectHandoffSurviveOutageAndGenerateCopilot() throws Exception {
        ShopFixture shopA = createShop("stya");
        ShopFixture shopB = createShop("styb");
        String validProductId = createPublishedProduct(shopA.ownerToken(), shopA.shopId(), "Áo Dài Sen Hồng");
        String foreignProductId = createPublishedProduct(shopB.ownerToken(), shopB.shopId(), "Đầm Shop B Bí Mật");

        reset(aiServicePort);
        when(aiServicePort.isEnabled()).thenReturn(true);
        when(aiServicePort.generateStylistReply(any())).thenReturn(new AiClientDtos.StylistReplyResult(
            "Dạ shop gợi ý mẫu Áo Dài Sen Hồng đang sẵn lịch ạ!",
            List.of(
                new AiClientDtos.StylistCardPayload(validProductId, null, "Áo Dài Sen Hồng", null, "S", "Hồng", "500.000đ", "Còn trống", "Hợp dáng"),
                new AiClientDtos.StylistCardPayload(foreignProductId, null, "Đầm Shop B Bí Mật", null, "M", "Đỏ", "900.000đ", "Còn trống", "Cross-tenant attack")
            ),
            false,
            "Khách tìm áo dài hồng",
            List.of("search_catalog"),
            "gemini-2.5-flash"
        ));

        // 1. Start guest chat in shopA & send message -> AI replies with ONLY valid shopA card
        ApiResp created = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations",
            null,
            null,
            Map.of("guestName", "Minh Thư")
        );
        assertEquals(201, created.status(), created.rawBody());
        String convId = created.json().path("conversation").path("id").asString();
        String visitorToken = created.json().path("visitorToken").asString();

        ApiResp msg1 = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + convId + "/messages",
            null,
            visitorToken,
            Map.of("body", "Tư vấn áo dài hồng đi tiệc", "attachments", List.of())
        );
        assertEquals(201, msg1.status(), msg1.rawBody());

        ApiResp thread1 = request(
            "GET",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + convId + "/messages",
            null,
            visitorToken,
            null
        );
        assertEquals(200, thread1.status(), thread1.rawBody());
        assertEquals(2, thread1.json().size(), "Expected CUSTOMER + AI_STYLIST messages");
        JsonNode aiMsg = thread1.json().get(1);
        assertEquals("AI_STYLIST", aiMsg.path("senderType").asString());
        assertEquals(1, aiMsg.path("structuredCards").size(), "Foreign shop card MUST be stripped");
        assertEquals(validProductId, aiMsg.path("structuredCards").get(0).path("productId").asString());

        // 2. Staff Copilot draft
        when(aiServicePort.generateCopilotDraft(any())).thenReturn(new AiClientDtos.StylistCopilotResult(
            "Khách quan tâm Áo Dài Sen Hồng",
            List.of("Chị cho shop xin ngày lấy đồ nhé!", "Shop mời chị ghé thử mẫu ạ.")
        ));
        ApiResp copilotResp = request(
            "POST",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations/" + convId + "/copilot",
            shopA.ownerToken(),
            null,
            Map.of()
        );
        assertEquals(200, copilotResp.status(), copilotResp.rawBody());
        assertEquals(2, copilotResp.json().path("suggestedReplies").size());

        // 3. Staff replies -> HUMAN_HANDOFF -> next guest message MUST NOT call AI
        ApiResp staffReply = request(
            "POST",
            "/v1/shops/" + shopA.shopId() + "/chat/conversations/" + convId + "/messages",
            shopA.ownerToken(),
            null,
            Map.of("body", "Chào chị, em hỗ trợ trực tiếp ạ!")
        );
        assertEquals(201, staffReply.status(), staffReply.rawBody());

        clearInvocations(aiServicePort);
        ApiResp msg2 = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + convId + "/messages",
            null,
            visitorToken,
            Map.of("body", "Cảm ơn em, chị muốn thử thứ 7", "attachments", List.of())
        );
        assertEquals(201, msg2.status(), msg2.rawBody());
        verify(aiServicePort, never()).generateStylistReply(any());

        // 4. AI outage resilience: fresh conversation, AI throws -> still returns 201 Created without 500
        reset(aiServicePort);
        when(aiServicePort.isEnabled()).thenReturn(true);
        when(aiServicePort.generateStylistReply(any())).thenThrow(new RuntimeException("ai-service connection refused"));

        ApiResp created2 = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations",
            null,
            null,
            Map.of("guestName", "Khách Outage")
        );
        String conv2Id = created2.json().path("conversation").path("id").asString();
        String token2 = created2.json().path("visitorToken").asString();

        ApiResp msgOutage = request(
            "POST",
            "/v1/storefront/shops/" + shopA.shopSlug() + "/chat/conversations/" + conv2Id + "/messages",
            null,
            token2,
            Map.of("body", "Shop ơi còn hàng không?", "attachments", List.of())
        );
        assertEquals(201, msgOutage.status(), "Customer message must succeed even if AI throws");
    }

    private String createPublishedProduct(String token, String shopId, String title) throws Exception {
        String sku = "STY-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        ApiResp prodResp = request(
            "POST",
            "/v1/shops/" + shopId + "/products",
            token,
            null,
            Map.of(
                "sku", sku,
                "title", title,
                "description", "Lụa cao cấp",
                "supportsRental", true,
                "supportsSale", false,
                "isPublished", true,
                "variants", List.of(Map.of(
                    "variantSku", sku + "-S",
                    "sizeLabel", "S",
                    "colorLabel", "Hồng",
                    "rentalBasePrice", 500000,
                    "rentalBaseDays", 3,
                    "rentalExtraDayPrice", 100000,
                    "securityDepositAmount", 300000
                ))
            )
        );
        assertEquals(201, prodResp.status(), prodResp.rawBody());
        return prodResp.json().path("id").asString();
    }

    private ShopFixture createShop(String suffix) throws Exception {
        String email = "owner-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 6) + "@dipxinh.vn";
        ApiResp reg = request("POST", "/v1/auth/register", null, null, Map.of(
            "email", email,
            "password", "Secret123456!",
            "displayName", "Owner " + suffix
        ));
        assertTrue(reg.status() == 200 || reg.status() == 201, reg.rawBody());
        String token = reg.json() != null && reg.json().hasNonNull("accessToken")
            ? reg.json().get("accessToken").asString()
            : request("POST", "/v1/auth/login", null, null, Map.of("email", email, "password", "Secret123456!")).json().get("accessToken").asString();
        String slug = "shop-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 5);
        ApiResp shopResp = request("POST", "/v1/shops", token, null, Map.of("name", "Shop " + suffix, "slug", slug));
        assertEquals(201, shopResp.status(), shopResp.rawBody());
        return new ShopFixture(token, shopResp.json().path("id").asString(), slug);
    }

    private ApiResp request(
        String method,
        String path,
        String bearerToken,
        String visitorToken,
        Object body
    ) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (visitorToken != null) {
            builder.header("X-Visitor-Token", visitorToken);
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
