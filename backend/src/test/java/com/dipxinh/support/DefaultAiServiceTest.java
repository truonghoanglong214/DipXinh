package com.dipxinh.support;

import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.*;
import com.dipxinh.support.internal.application.dto.InternalAiDtos.CatalogSearchProductResult;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort.LlmResponse;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort.LlmToolCall;
import com.dipxinh.support.internal.application.service.DefaultAiService;
import com.dipxinh.support.internal.application.service.InternalAiToolService;
import com.dipxinh.support.internal.domain.AiTriageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DefaultAiServiceTest {

    private GeminiLlmPort llm;
    private InternalAiToolService toolService;
    private DefaultAiService aiService;

    @BeforeEach
    void setUp() {
        llm = mock(GeminiLlmPort.class);
        toolService = mock(InternalAiToolService.class);
        when(llm.isConfigured()).thenReturn(true);
        when(llm.modelName()).thenReturn("gemini-2.5-flash");
        aiService = new DefaultAiService(llm, toolService, new ObjectMapper());
    }

    @Test
    void shouldTriageTicketWithNormalizationAndFallback() {
        when(llm.generateJson(anyString(), anyString(), anyList())).thenReturn(new LlmResponse(
            """
                ```json
                {"suggestedPriority":"urgent","suggestedCategory":"INVALID","summary":"Shop báo lỗi thanh toán","confidence":1.4}
                ```
                """,
            List.of()
        ));

        AiTriageResult result = aiService.triageTicket(new TriageRequest(
            "TK-001", "Aurora", "ORDER_PAYMENT", "LOW",
            "Lỗi xác nhận CK", "Bấm xác nhận báo lỗi 500", "/dashboard/orders",
            Map.of("failedOutbox24h", 2), List.of()
        ));

        assertEquals("URGENT", result.suggestedPriority());
        assertEquals("ORDER_PAYMENT", result.suggestedCategory());
        assertEquals("Shop báo lỗi thanh toán", result.summary());
        assertEquals(1.0, result.confidence());
        assertTrue(result.draftReply().contains("TK-001"));
        assertEquals("gemini-2.5-flash", result.model());
    }

    @Test
    void shouldGenerateInsightsAndCopilotDrafts() {
        when(llm.generateJson(anyString(), contains("2026-12-01"), anyList())).thenReturn(new LlmResponse(
            "{\"headline\":\"Doanh thu tăng 18%\",\"highlights\":[\"A\",\"B\",\"C\",\"D\",\"E\"],\"risks\":[\"R1\"],\"recommendedActions\":[\"Act1\"]}",
            List.of()
        ));

        ShopInsightsResult insights = aiService.generateShopInsights(new ShopInsightsRequest(
            "Aurora", "2026-12-01", "2026-12-20", Map.of("rentalRevenue", 5_000_000)
        ));
        assertEquals("Doanh thu tăng 18%", insights.headline());
        assertEquals(4, insights.highlights().size());
        assertEquals(List.of("R1"), insights.risks());

        when(llm.generateJson(anyString(), contains("Lịch sử hội thoại"), anyList())).thenReturn(new LlmResponse(
            "{\"conversationSummary\":\"Khách hỏi áo dài size M\",\"suggestedReplies\":[\"Dạ còn ạ\",\"Chị ghé thử nhé\",\"Shop giữ giúp ạ\",\"Dư\"]}",
            List.of()
        ));

        StylistCopilotResult copilot = aiService.generateCopilotDraft(new StylistCopilotRequest(
            "Aurora", "Nhẹ nhàng", List.of(new ChatTurnPayload("CUSTOMER", "Có áo dài size M không?"))
        ));
        assertEquals("Khách hỏi áo dài size M", copilot.conversationSummary());
        assertEquals(3, copilot.suggestedReplies().size());
    }

    @Test
    void shouldRunToolCallingLoopAndStripHallucinatedCards() {
        UUID shopId = UUID.randomUUID();
        UUID validProductId = UUID.randomUUID();
        String fakeProductId = UUID.randomUUID().toString();

        when(toolService.searchCatalog(eq(shopId), any())).thenReturn(List.of(
            new CatalogSearchProductResult(
                validProductId, "Áo Dài Sen", "Áo dài", "Lụa tơ tằm", true, false, null, "[]", List.of()
            )
        ));

        when(llm.generateWithTools(anyString(), anyList(), anyList()))
            .thenReturn(new LlmResponse("", List.of(
                new LlmToolCall("search_catalog", Map.of("query", "áo dài", "mode", "RENT"))
            )))
            .thenReturn(new LlmResponse(
                """
                    {
                      "replyText": "Shop gợi ý mẫu Áo Dài Sen ạ!",
                      "cards": [
                        {"productId": "%s", "title": "Áo Dài Sen"},
                        {"productId": "%s", "title": "Sản phẩm bịa"}
                      ],
                      "handoffSuggested": true,
                      "conversationSummary": "Khách cần áo dài"
                    }
                    """.formatted(validProductId, fakeProductId),
                List.of()
            ));

        StylistReplyResult reply = aiService.generateStylistReply(new StylistReplyRequest(
            shopId.toString(), "Aurora", "Lịch sự", "2026-12-25",
            List.of(new ChatTurnPayload("CUSTOMER", "Tìm áo dài thuê")), List.of()
        ));

        assertEquals("Shop gợi ý mẫu Áo Dài Sen ạ!", reply.replyText());
        assertEquals(1, reply.cards().size());
        assertEquals(validProductId.toString(), reply.cards().get(0).productId());
        assertTrue(reply.handoffSuggested());
        assertEquals(List.of("search_catalog"), reply.toolsCalled());
        verify(toolService, times(1)).searchCatalog(eq(shopId), any());
    }

    @Test
    void shouldReturnToolErrorToModelInsteadOfCrashing() {
        UUID shopId = UUID.randomUUID();
        when(toolService.lookupOrder(eq(shopId), eq("BAD"), eq("0900000000")))
            .thenThrow(new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn"));

        when(llm.generateWithTools(anyString(), anyList(), anyList()))
            .thenReturn(new LlmResponse("", List.of(
                new LlmToolCall("lookup_order", Map.of("orderCode", "BAD", "phone", "0900000000"))
            )))
            .thenReturn(new LlmResponse(
                "{\"replyText\":\"Chưa tìm thấy đơn hàng ạ.\",\"cards\":[],\"handoffSuggested\":false,\"conversationSummary\":\"Sai mã đơn\"}",
                List.of()
            ));

        StylistReplyResult reply = aiService.generateStylistReply(new StylistReplyRequest(
            shopId.toString(), "Aurora", null, "2026-12-25",
            List.of(new ChatTurnPayload("CUSTOMER", "Tra đơn BAD sđt 0900000000")), List.of()
        ));

        assertEquals("Chưa tìm thấy đơn hàng ạ.", reply.replyText());
        assertEquals(List.of("lookup_order"), reply.toolsCalled());
    }
}
