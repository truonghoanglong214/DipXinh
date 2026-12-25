package com.dipxinh.support.internal.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure domain policies, normalization helpers, anti-hallucination card filtering,
 * and system prompt templates for AI workflows (zero framework dependencies).
 */
public final class AiPromptPolicies {

    public static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "URGENT");
    public static final Set<String> VALID_CATEGORIES = Set.of(
        "BUG_SYSTEM", "BILLING_SAAS", "ORDER_PAYMENT", "ACCOUNT_ACCESS", "FEATURE_REQUEST", "OTHER"
    );

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile(
        "^```(?:json)?\\s*(.*?)\\s*```$",
        Pattern.DOTALL | Pattern.CASE_INSENSITIVE
    );

    private AiPromptPolicies() {}

    /**
     * Strips optional markdown ```json fences and extracts the outermost JSON object span if prose surrounds it.
     */
    public static String extractJsonObjectText(String rawText) {
        if (rawText == null) {
            return "";
        }
        String cleaned = rawText.trim();
        if (cleaned.isEmpty()) {
            return "";
        }
        Matcher matcher = CODE_FENCE_PATTERN.matcher(cleaned);
        if (matcher.matches()) {
            cleaned = matcher.group(1).trim();
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start != -1 && end > start) {
            return cleaned.substring(start, end + 1);
        }
        return cleaned;
    }

    public static String normalizePriority(Object value, String fallback) {
        String candidate = value != null ? value.toString().trim().toUpperCase(Locale.ROOT) : "";
        if (VALID_PRIORITIES.contains(candidate)) {
            return candidate;
        }
        String fb = fallback != null ? fallback.trim().toUpperCase(Locale.ROOT) : "MEDIUM";
        return VALID_PRIORITIES.contains(fb) ? fb : "MEDIUM";
    }

    public static String normalizeCategory(Object value, String fallback) {
        String candidate = value != null ? value.toString().trim().toUpperCase(Locale.ROOT) : "";
        if (VALID_CATEGORIES.contains(candidate)) {
            return candidate;
        }
        String fb = fallback != null ? fallback.trim().toUpperCase(Locale.ROOT) : "OTHER";
        return VALID_CATEGORIES.contains(fb) ? fb : "OTHER";
    }

    public static double clampConfidence(Object value) {
        if (value == null) {
            return 0.5;
        }
        double num;
        if (value instanceof Number n) {
            num = n.doubleValue();
        } else {
            try {
                num = Double.parseDouble(value.toString().trim());
            } catch (NumberFormatException ex) {
                return 0.5;
            }
        }
        if (Double.isNaN(num) || Double.isInfinite(num)) {
            return 0.5;
        }
        double rounded = Math.round(num * 100.0) / 100.0;
        return Math.max(0.0, Math.min(1.0, rounded));
    }

    /**
     * Removes any product card whose productId was never returned by verified catalog/availability tools.
     */
    public static List<StylistProductCard> filterGroundedCards(
        List<StylistProductCard> cards,
        Set<String> verifiedProductIds
    ) {
        if (cards == null || cards.isEmpty() || verifiedProductIds == null || verifiedProductIds.isEmpty()) {
            return List.of();
        }
        List<StylistProductCard> grounded = new ArrayList<>();
        for (StylistProductCard card : cards) {
            if (card != null && card.productId() != null && verifiedProductIds.contains(card.productId())) {
                grounded.add(card);
            }
        }
        return grounded;
    }

    public static List<String> coerceStringList(Object value, int maxItems) {
        if (!(value instanceof List<?> list) || maxItems <= 0) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (Object element : list) {
            if (element == null) {
                continue;
            }
            String trimmed = element.toString().trim();
            if (!trimmed.isEmpty()) {
                items.add(trimmed);
                if (items.size() >= maxItems) {
                    break;
                }
            }
        }
        return items;
    }

    public static String buildTriageSystemPrompt() {
        return """
            Bạn là chuyên gia kỹ thuật & chăm sóc khách hàng của nền tảng SaaS thời trang DịpXinh.
            Hãy phân tích ticket hỗ trợ từ chủ cửa hàng (kèm ảnh chụp màn hình và thông số sức khỏe shop nếu có).
            BẮT BUỘC trả về JSON hợp lệ theo schema:
            {
              "suggestedPriority": "LOW | MEDIUM | HIGH | URGENT",
              "suggestedCategory": "BUG_SYSTEM | BILLING_SAAS | ORDER_PAYMENT | ACCOUNT_ACCESS | FEATURE_REQUEST | OTHER",
              "summary": "Tóm tắt 1-2 câu ngắn gọn bằng tiếng Việt",
              "suspectedRootCause": "Nguyên nhân nghi ngờ ngắn gọn (không bịa đặt)",
              "draftReply": "Bản nháp phản hồi lịch sự, chuyên nghiệp bằng tiếng Việt gửi cho shop",
              "confidence": 0.0
            }
            Chỉ trả về JSON, không thêm markdown.""";
    }

    public static String buildInsightsSystemPrompt() {
        return """
            Bạn là cố vấn tài chính & vận hành cho chủ cửa hàng thời trang bán & cho thuê DịpXinh.
            Chỉ dựa trên số liệu thật được cung cấp (tuyệt đối không bịa số).
            Trả về JSON hợp lệ bằng tiếng Việt:
            {
              "headline": "Một câu nhận định nổi bật nhất kỳ này",
              "highlights": ["Tối đa 3 điểm tích cực có kèm số liệu"],
              "risks": ["Tối đa 3 rủi ro về cọc, trễ hạn, dòng tiền hoặc tồn đọng"],
              "recommendedActions": ["Tối đa 4 hành động cụ thể chủ shop nên làm ngay"]
            }
            Chỉ trả về JSON.""";
    }

    public static String buildStylistSystemPrompt(String shopName, String shopPersona, String currentDateIso) {
        String personaBlock = (shopPersona != null && !shopPersona.isBlank())
            ? "\nPhong cách tư vấn riêng của shop: " + shopPersona.trim() + "\n"
            : "";
        String dateBlock = (currentDateIso != null && !currentDateIso.isBlank())
            ? "\nNgày hiện tại (UTC/ISO): " + currentDateIso.trim() + "\n"
            : "";
        return "Bạn là AI Stylist & Tư vấn viên thời trang chuyên nghiệp của cửa hàng '" + shopName + "' trên DịpXinh."
            + personaBlock
            + dateBlock
            + "\nQUY TẮC BẮT BUỘC:\n"
            + "1. Luôn gọi công cụ (tools) để kiểm tra dữ liệu THẬT trước khi gợi ý sản phẩm, giá, lịch trống thuê hoặc tra cứu đơn hàng.\n"
            + "2. Tuyệt đối KHÔNG bịa mã sản phẩm, giá thuê, số lượng còn trống hoặc trạng thái đơn hàng.\n"
            + "3. Khi khách hỏi gợi ý đồ hoặc gửi ảnh phong cách, hãy gọi search_catalog (và check_availability nếu khách có ngày thuê).\n"
            + "4. Khi khách muốn tra cứu đơn hàng, BẮT BUỘC cần cả mã đơn và số điện thoại rồi mới gọi lookup_order.\n"
            + "5. Nếu khách yêu cầu gặp nhân viên thật, khiếu nại nhạy cảm hoặc vượt quá phạm vi tư vấn, đặt handoffSuggested = true.\n"
            + "6. Khi kết thúc câu trả lời, BẮT BUỘC trả về JSON hợp lệ:\n"
            + "{\n"
            + "  \"replyText\": \"Câu trả lời thân thiện bằng tiếng Việt\",\n"
            + "  \"cards\": [\n"
            + "    {\"productId\": \"...\", \"variantId\": \"...\", \"title\": \"...\", \"imageUrl\": \"...\", \"sizeLabel\": \"...\", \"colorLabel\": \"...\", \"priceLabel\": \"...\", \"availabilityLabel\": \"...\", \"reason\": \"...\"}\n"
            + "  ],\n"
            + "  \"handoffSuggested\": false,\n"
            + "  \"conversationSummary\": \"Tóm tắt nhu cầu khách hàng dưới 160 ký tự\"\n"
            + "}";
    }

    public static String buildCopilotSystemPrompt(String shopName, String shopPersona) {
        String personaBlock = (shopPersona != null && !shopPersona.isBlank())
            ? " Phong cách shop: " + shopPersona.trim() + "."
            : "";
        return "Bạn là trợ lý AI Copilot nội bộ giúp nhân viên cửa hàng '" + shopName + "' trả lời khách nhanh và lịch sự."
            + personaBlock
            + "\nDựa vào lịch sử hội thoại, trả về JSON hợp lệ bằng tiếng Việt:\n"
            + "{\n"
            + "  \"conversationSummary\": \"Tóm tắt ngắn gọn nhu cầu/tình trạng khách hàng\",\n"
            + "  \"suggestedReplies\": [\"2 đến 3 câu trả lời ngắn gọn, tự nhiên để nhân viên gửi ngay\"]\n"
            + "}";
    }
}
