package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.application.dto.AiClientDtos.InlineImage;

import java.util.List;
import java.util.Map;

/**
 * Outbound port abstracting the LLM REST provider (Gemini).
 */
public interface GeminiLlmPort {

    record LlmToolCall(String name, Map<String, Object> args) {}

    record LlmResponse(String text, List<LlmToolCall> toolCalls) {}

    boolean isConfigured();

    String modelName();

    LlmResponse generateJson(String systemPrompt, String userText, List<InlineImage> images);

    LlmResponse generateWithTools(
        String systemPrompt,
        List<Map<String, Object>> messages,
        List<Map<String, Object>> toolDeclarations
    );
}
