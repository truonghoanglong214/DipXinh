package com.dipxinh.support.internal.application.service;

import com.dipxinh.shared.exception.DipXinhException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.*;
import com.dipxinh.support.internal.application.dto.InternalAiDtos.AvailabilityCheckCommand;
import com.dipxinh.support.internal.application.dto.InternalAiDtos.CatalogSearchQuery;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort.LlmResponse;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort.LlmToolCall;
import com.dipxinh.support.internal.domain.AiPromptPolicies;
import com.dipxinh.support.internal.domain.AiTriageResult;
import com.dipxinh.support.internal.domain.StylistProductCard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * In-process AI orchestrator implementing ticket triage, shop analytics insights,
 * staff copilot reply drafts, and the bounded multi-turn AI Stylist tool-calling loop.
 */
@Service
public class DefaultAiService implements AiServicePort {

    private static final Logger log = LoggerFactory.getLogger(DefaultAiService.class);
    private static final int MAX_TOOL_ITERATIONS = 4;
    private static final int MAX_CALLS_PER_TURN = 5;
    private static final int MAX_HISTORY_TURNS = 12;
    private static final int MAX_COPILOT_TURNS = 15;
    private static final int MAX_IMAGES_PER_TURN = 2;

    private static final List<Map<String, Object>> STYLIST_TOOL_DECLARATIONS = buildToolDeclarations();

    private final GeminiLlmPort llm;
    private final InternalAiToolService toolService;
    private final ObjectMapper objectMapper;

    public DefaultAiService(
        GeminiLlmPort llm,
        InternalAiToolService toolService,
        ObjectMapper objectMapper
    ) {
        this.llm = llm;
        this.toolService = toolService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isEnabled() {
        return llm.isConfigured();
    }

    @Override
    public AiTriageResult triageTicket(TriageRequest request) {
        String diagnosticsJson = toJsonQuietly(request.diagnostics() != null ? request.diagnostics() : Map.of());
        String userText = "Mã ticket: " + safeStr(request.ticketCode()) + "\n"
            + "Cửa hàng: " + safeStr(request.shopName()) + "\n"
            + "Danh mục shop chọn: " + safeStr(request.category()) + "\n"
            + "Mức ưu tiên shop chọn: " + safeStr(request.priority()) + "\n"
            + "Trang phát sinh: " + (blankToNull(request.pageUrl()) != null ? request.pageUrl() : "N/A") + "\n"
            + "Tiêu đề: " + safeStr(request.subject()) + "\n"
            + "Mô tả chi tiết:\n" + safeStr(request.description()) + "\n"
            + "Thông số chẩn đoán shop (không có PII):\n" + diagnosticsJson + "\n";

        LlmResponse response = llm.generateJson(
            AiPromptPolicies.buildTriageSystemPrompt(),
            userText,
            request.images() != null ? request.images() : List.of()
        );
        Map<String, Object> parsed = parseJsonMap(response.text());

        String summary = truncate(stringOrDefault(parsed.get("summary"), request.subject()), 400);
        String rootCause = truncate(
            stringOrDefault(parsed.get("suspectedRootCause"), "Chưa đủ dữ liệu xác định nguyên nhân."),
            500
        );
        String defaultReply = "Chào " + safeStr(request.shopName())
            + ", đội ngũ DịpXinh đã tiếp nhận yêu cầu " + safeStr(request.ticketCode()) + " và đang kiểm tra.";
        String draftReply = truncate(stringOrDefault(parsed.get("draftReply"), defaultReply), 1200);

        return new AiTriageResult(
            AiPromptPolicies.normalizePriority(parsed.get("suggestedPriority"), request.priority()),
            AiPromptPolicies.normalizeCategory(parsed.get("suggestedCategory"), request.category()),
            summary,
            rootCause,
            draftReply,
            AiPromptPolicies.clampConfidence(parsed.get("confidence")),
            llm.modelName()
        );
    }

    @Override
    public ShopInsightsResult generateShopInsights(ShopInsightsRequest request) {
        String analyticsJson = toJsonQuietly(request.analytics() != null ? request.analytics() : Map.of());
        String userText = "Cửa hàng: " + safeStr(request.shopName()) + "\n"
            + "Kỳ phân tích: " + safeStr(request.fromDate()) + " đến " + safeStr(request.toDate()) + "\n"
            + "Số liệu tổng hợp (không có PII):\n" + analyticsJson + "\n";

        LlmResponse response = llm.generateJson(
            AiPromptPolicies.buildInsightsSystemPrompt(),
            userText,
            List.of()
        );
        Map<String, Object> parsed = parseJsonMap(response.text());
        String defaultHeadline = "Tổng quan kinh doanh từ " + safeStr(request.fromDate()) + " đến " + safeStr(request.toDate());

        return new ShopInsightsResult(
            truncate(stringOrDefault(parsed.get("headline"), defaultHeadline), 300),
            AiPromptPolicies.coerceStringList(parsed.get("highlights"), 4),
            AiPromptPolicies.coerceStringList(parsed.get("risks"), 4),
            AiPromptPolicies.coerceStringList(parsed.get("recommendedActions"), 5),
            llm.modelName()
        );
    }

    @Override
    public StylistCopilotResult generateCopilotDraft(StylistCopilotRequest request) {
        List<ChatTurnPayload> history = request.history() != null ? request.history() : List.of();
        int fromIdx = Math.max(0, history.size() - MAX_COPILOT_TURNS);
        StringBuilder transcript = new StringBuilder();
        for (int i = fromIdx; i < history.size(); i++) {
            ChatTurnPayload t = history.get(i);
            transcript.append('[').append(safeStr(t.senderType())).append("]: ").append(safeStr(t.body())).append('\n');
        }
        LlmResponse response = llm.generateJson(
            AiPromptPolicies.buildCopilotSystemPrompt(safeStr(request.shopName()), request.shopPersona()),
            "Lịch sử hội thoại:\n" + transcript,
            List.of()
        );
        Map<String, Object> parsed = parseJsonMap(response.text());
        return new StylistCopilotResult(
            truncate(safeStr(parsed.get("conversationSummary") != null ? parsed.get("conversationSummary").toString() : ""), 300),
            AiPromptPolicies.coerceStringList(parsed.get("suggestedReplies"), 3)
        );
    }

    @Override
    public StylistReplyResult generateStylistReply(StylistReplyRequest request) {
        UUID shopId = UUID.fromString(request.shopId());
        String systemPrompt = AiPromptPolicies.buildStylistSystemPrompt(
            safeStr(request.shopName()),
            request.shopPersona(),
            request.currentDateIso()
        );

        List<Map<String, Object>> messages = buildGeminiMessages(request.history(), request.images());
        List<String> toolsCalled = new ArrayList<>();
        Set<String> verifiedProductIds = new LinkedHashSet<>();
        String finalText = "";
        boolean completedWithoutLoopExhaustion = false;

        for (int iter = 0; iter < MAX_TOOL_ITERATIONS; iter++) {
            LlmResponse response = llm.generateWithTools(systemPrompt, messages, STYLIST_TOOL_DECLARATIONS);
            if (response.toolCalls() == null || response.toolCalls().isEmpty()) {
                finalText = response.text();
                completedWithoutLoopExhaustion = true;
                break;
            }

            List<Map<String, Object>> modelParts = new ArrayList<>();
            List<Map<String, Object>> responseParts = new ArrayList<>();
            int callsLimit = Math.min(MAX_CALLS_PER_TURN, response.toolCalls().size());
            for (int c = 0; c < callsLimit; c++) {
                LlmToolCall call = response.toolCalls().get(c);
                Map<String, Object> args = call.args() != null ? call.args() : Map.of();
                toolsCalled.add(call.name());
                modelParts.add(Map.of("functionCall", Map.of("name", call.name(), "args", args)));

                Object toolResult = dispatchTool(shopId, call.name(), args);
                verifiedProductIds.addAll(extractVerifiedProductIds(call.name(), toolResult));
                responseParts.add(Map.of(
                    "functionResponse", Map.of(
                        "name", call.name(),
                        "response", Map.of("result", toolResult)
                    )
                ));
            }
            messages.add(Map.of("role", "model", "parts", modelParts));
            messages.add(Map.of("role", "user", "parts", responseParts));
        }

        if (!completedWithoutLoopExhaustion) {
            LlmResponse last = llm.generateWithTools(systemPrompt, messages, List.of());
            finalText = last.text();
        }

        Map<String, Object> parsed = parseJsonMap(finalText);
        String defaultFallback = "Dạ shop đã nhận tin nhắn, chị chờ một chút để nhân viên hỗ trợ nhé!";
        String replyText = stringOrDefault(
            parsed.get("replyText"),
            (finalText != null && !finalText.isBlank()) ? finalText : defaultFallback
        );

        List<StylistProductCard> parsedCards = parseCards(parsed.get("cards"));
        List<StylistProductCard> groundedCards = AiPromptPolicies.filterGroundedCards(parsedCards, verifiedProductIds);
        List<StylistCardPayload> cardPayloads = groundedCards.stream()
            .map(c -> new StylistCardPayload(
                c.productId(), c.variantId(), c.title(), c.imageUrl(),
                c.sizeLabel(), c.colorLabel(), c.priceLabel(), c.availabilityLabel(), c.reason()
            ))
            .toList();

        boolean handoffSuggested = Boolean.TRUE.equals(parsed.get("handoffSuggested"))
            || "true".equalsIgnoreCase(String.valueOf(parsed.get("handoffSuggested")));
        String summary = truncate(
            parsed.get("conversationSummary") != null ? parsed.get("conversationSummary").toString().trim() : "",
            300
        );

        return new StylistReplyResult(
            replyText,
            cardPayloads,
            handoffSuggested,
            summary,
            toolsCalled,
            llm.modelName()
        );
    }

    private List<Map<String, Object>> buildGeminiMessages(List<ChatTurnPayload> history, List<InlineImage> images) {
        List<Map<String, Object>> messages = new ArrayList<>();
        List<ChatTurnPayload> turns = history != null ? history : List.of();
        int fromIdx = Math.max(0, turns.size() - MAX_HISTORY_TURNS);
        int sliceLen = turns.size() - fromIdx;

        for (int i = 0; i < sliceLen; i++) {
            ChatTurnPayload turn = turns.get(fromIdx + i);
            boolean isModel = "AI_STYLIST".equals(turn.senderType()) || "SHOP_STAFF".equals(turn.senderType());
            String role = isModel ? "model" : "user";
            List<Map<String, Object>> parts = new ArrayList<>();
            parts.add(Map.of("text", safeStr(turn.body())));
            boolean isLastCustomer = (i == sliceLen - 1) && !isModel;
            if (isLastCustomer && images != null) {
                int imgCount = 0;
                for (InlineImage img : images) {
                    if (imgCount >= MAX_IMAGES_PER_TURN) {
                        break;
                    }
                    if (img != null && img.dataBase64() != null && img.mimeType() != null) {
                        parts.add(Map.of("inlineData", Map.of(
                            "mimeType", img.mimeType(),
                            "data", img.dataBase64()
                        )));
                        imgCount++;
                    }
                }
            }
            messages.add(Map.of("role", role, "parts", parts));
        }

        if (messages.isEmpty()) {
            messages.add(Map.of("role", "user", "parts", List.of(Map.of("text", "Xin chào"))));
        }
        return messages;
    }

    private Object dispatchTool(UUID shopId, String toolName, Map<String, Object> args) {
        try {
            return switch (toolName) {
                case "get_shop_context" -> toGenericObject(toolService.getShopContext(shopId));
                case "search_catalog" -> toGenericObject(toolService.searchCatalog(shopId, new CatalogSearchQuery(
                    asNullableString(args.get("query")),
                    asNullableString(args.get("mode")),
                    asBigDecimal(args.get("maxBudget")),
                    asNullableString(args.get("size")),
                    asNullableString(args.get("color")),
                    asInteger(args.get("limit"))
                )));
                case "check_availability" -> toGenericObject(toolService.checkAvailability(shopId, new AvailabilityCheckCommand(
                    asUuidList(args.get("variantIds")),
                    asInstant(args.get("pickupAt")),
                    asInstant(args.get("returnDueAt"))
                )));
                case "get_fitting_slots" -> toGenericObject(toolService.getFittingSlots(shopId, asLocalDate(args.get("date"))));
                case "lookup_order" -> toGenericObject(toolService.lookupOrder(
                    shopId,
                    safeStr(asNullableString(args.get("orderCode"))),
                    safeStr(asNullableString(args.get("phone")))
                ));
                default -> Map.of("error", "Unknown tool: " + toolName);
            };
        } catch (DipXinhException ex) {
            return Map.of("error", ex.getMessage(), "code", ex.getCode());
        } catch (RuntimeException ex) {
            log.warn("In-process AI tool '{}' failed for shop {}: {}", toolName, shopId, ex.getMessage());
            return Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Tool execution failed");
        }
    }

    private Set<String> extractVerifiedProductIds(String toolName, Object result) {
        if (!"search_catalog".equals(toolName) && !"check_availability".equals(toolName)) {
            return Set.of();
        }
        if (!(result instanceof List<?> list)) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                Object pid = map.get("productId");
                if (pid != null && !pid.toString().isBlank()) {
                    ids.add(pid.toString());
                }
            }
        }
        return ids;
    }

    private List<StylistProductCard> parseCards(Object rawCards) {
        if (!(rawCards instanceof List<?> list)) {
            return List.of();
        }
        List<StylistProductCard> cards = new ArrayList<>();
        for (Object item : list) {
            if (cards.size() >= 5) {
                break;
            }
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            String productId = asNullableString(map.get("productId"));
            if (productId == null) {
                continue;
            }
            cards.add(new StylistProductCard(
                productId,
                asNullableString(map.get("variantId")),
                safeStr(asNullableString(map.get("title"))),
                asNullableString(map.get("imageUrl")),
                asNullableString(map.get("sizeLabel")),
                asNullableString(map.get("colorLabel")),
                asNullableString(map.get("priceLabel")),
                asNullableString(map.get("availabilityLabel")),
                asNullableString(map.get("reason"))
            ));
        }
        return cards;
    }

    private Object toGenericObject(Object value) {
        return objectMapper.convertValue(value, Object.class);
    }

    private Map<String, Object> parseJsonMap(String rawText) {
        String extracted = AiPromptPolicies.extractJsonObjectText(rawText);
        if (extracted.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, Object> map = objectMapper.readValue(extracted, new TypeReference<Map<String, Object>>() {});
            return map != null ? map : Map.of();
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    private String toJsonQuietly(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (RuntimeException ex) {
            return "{}";
        }
    }

    private static List<Map<String, Object>> buildToolDeclarations() {
        return List.of(
            Map.of(
                "name", "get_shop_context",
                "description", "Lấy thông tin cửa hàng, giờ mở cửa, phí ship, chính sách đệm giặt ủi và ân hạn trả trễ.",
                "parameters", Map.of("type", "OBJECT", "properties", Map.of())
            ),
            Map.of(
                "name", "search_catalog",
                "description", "Tìm sản phẩm đang mở bán/cho thuê công khai của đúng cửa hàng này.",
                "parameters", Map.of(
                    "type", "OBJECT",
                    "properties", Map.of(
                        "query", Map.of("type", "STRING", "description", "Từ khóa tiếng Việt mô tả kiểu dáng/dịp/chất liệu"),
                        "mode", Map.of("type", "STRING", "description", "RENT, BUY, hoặc ANY"),
                        "maxBudget", Map.of("type", "NUMBER", "description", "Ngân sách tối đa (VND)"),
                        "size", Map.of("type", "STRING"),
                        "color", Map.of("type", "STRING"),
                        "limit", Map.of("type", "INTEGER")
                    )
                )
            ),
            Map.of(
                "name", "check_availability",
                "description", "Kiểm tra số lượng tồn thuê theo lịch sweep-line thật và tồn kho bán cho các variantIds.",
                "parameters", Map.of(
                    "type", "OBJECT",
                    "properties", Map.of(
                        "variantIds", Map.of("type", "ARRAY", "items", Map.of("type", "STRING")),
                        "pickupAt", Map.of("type", "STRING", "description", "ISO-8601 timestamp nhận đồ"),
                        "returnDueAt", Map.of("type", "STRING", "description", "ISO-8601 timestamp trả đồ")
                    ),
                    "required", List.of("variantIds")
                )
            ),
            Map.of(
                "name", "get_fitting_slots",
                "description", "Xem các khung giờ thử đồ còn trống tại cửa hàng theo ngày (YYYY-MM-DD).",
                "parameters", Map.of(
                    "type", "OBJECT",
                    "properties", Map.of("date", Map.of("type", "STRING", "description", "YYYY-MM-DD"))
                )
            ),
            Map.of(
                "name", "lookup_order",
                "description", "Tra cứu trạng thái đơn hàng an toàn (bắt buộc đúng mã đơn và số điện thoại khách).",
                "parameters", Map.of(
                    "type", "OBJECT",
                    "properties", Map.of(
                        "orderCode", Map.of("type", "STRING"),
                        "phone", Map.of("type", "STRING")
                    ),
                    "required", List.of("orderCode", "phone")
                )
            )
        );
    }

    private static String safeStr(String value) {
        return value != null ? value : "";
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String asNullableString(Object value) {
        return value == null ? null : blankToNull(value.toString());
    }

    private static BigDecimal asBigDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        try {
            return new BigDecimal(value.toString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer asInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static List<UUID> asUuidList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<UUID> result = new ArrayList<>();
        for (Object item : list) {
            if (item == null) {
                continue;
            }
            try {
                result.add(UUID.fromString(item.toString().trim()));
            } catch (IllegalArgumentException ignored) {
                // Skip invalid UUID returned by LLM
            }
        }
        return result;
    }

    private static Instant asInstant(Object value) {
        String s = asNullableString(value);
        if (s == null) {
            return null;
        }
        try {
            return Instant.parse(s);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static LocalDate asLocalDate(Object value) {
        String s = asNullableString(value);
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static String stringOrDefault(Object value, String fallback) {
        String s = asNullableString(value);
        return s != null ? s : safeStr(fallback);
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
