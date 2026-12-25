package com.dipxinh.support;

import com.dipxinh.support.internal.domain.AiPromptPolicies;
import com.dipxinh.support.internal.domain.StylistProductCard;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AiPromptPoliciesTest {

    @Test
    void shouldExtractJsonFromCodeFencesAndSurroundingProse() {
        String fenced = """
            ```json
            {"replyText":"Xin chào","handoffSuggested":false}
            ```
            """;
        assertEquals("{\"replyText\":\"Xin chào\",\"handoffSuggested\":false}", AiPromptPolicies.extractJsonObjectText(fenced));

        String withProse = "Dưới đây là kết quả: {\"headline\":\"Tốt\"} cảm ơn bạn.";
        assertEquals("{\"headline\":\"Tốt\"}", AiPromptPolicies.extractJsonObjectText(withProse));
        assertEquals("", AiPromptPolicies.extractJsonObjectText("   "));
        assertEquals("", AiPromptPolicies.extractJsonObjectText(null));
    }

    @Test
    void shouldNormalizePriorityCategoryAndClampConfidence() {
        assertEquals("URGENT", AiPromptPolicies.normalizePriority("urgent", "LOW"));
        assertEquals("HIGH", AiPromptPolicies.normalizePriority("INVALID", "high"));
        assertEquals("MEDIUM", AiPromptPolicies.normalizePriority("INVALID", "BAD"));

        assertEquals("BILLING_SAAS", AiPromptPolicies.normalizeCategory("billing_saas", "OTHER"));
        assertEquals("BUG_SYSTEM", AiPromptPolicies.normalizeCategory("UNKNOWN", "bug_system"));
        assertEquals("OTHER", AiPromptPolicies.normalizeCategory(null, "BAD"));

        assertEquals(1.0, AiPromptPolicies.clampConfidence(1.5));
        assertEquals(0.0, AiPromptPolicies.clampConfidence(-0.3));
        assertEquals(0.84, AiPromptPolicies.clampConfidence("0.836"));
        assertEquals(0.5, AiPromptPolicies.clampConfidence("not-a-number"));
        assertEquals(0.5, AiPromptPolicies.clampConfidence(Double.NaN));
    }

    @Test
    void shouldFilterOutUnverifiedOrHallucinatedProductCards() {
        StylistProductCard verified = new StylistProductCard("p-1", "v-1", "Áo Dài", null, "S", "Trắng", "500k", "Còn", "Đẹp");
        StylistProductCard hallucinated = new StylistProductCard("p-999", "v-999", "Áo Bịa", null, "M", "Đỏ", "900k", "Còn", "Fake");

        List<StylistProductCard> result = AiPromptPolicies.filterGroundedCards(
            List.of(verified, hallucinated),
            Set.of("p-1")
        );
        assertEquals(1, result.size());
        assertEquals("p-1", result.get(0).productId());

        assertTrue(AiPromptPolicies.filterGroundedCards(List.of(verified), Set.of()).isEmpty());
    }

    @Test
    void shouldCoerceStringListAndEnforceMaxItems() {
        List<String> coerced = AiPromptPolicies.coerceStringList(List.of("  a ", "", "b", "c", "d"), 2);
        assertEquals(List.of("a", "b"), coerced);
        assertTrue(AiPromptPolicies.coerceStringList("not-a-list", 3).isEmpty());
    }
}
