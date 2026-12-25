package com.dipxinh.support.internal.infrastructure.client;

import com.dipxinh.shared.exception.ServiceUnavailableException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.InlineImage;
import com.dipxinh.support.internal.application.port.out.GeminiLlmPort;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Native Spring RestClient adapter for the Google Gemini generateContent REST API.
 * Uses a pooled JDK HttpClient and passes the API key via the x-goog-api-key header.
 */
@Component
public class GeminiRestClientAdapter implements GeminiLlmPort {

    private static final String API_KEY_HEADER = "x-goog-api-key";
    private static final int MAX_INLINE_IMAGES = 2;

    private final AiServiceProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public GeminiRestClientAdapter(AiServiceProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(3, properties.getTimeoutSeconds())));
        String baseUrl = properties.getGeminiBaseUrl() != null && !properties.getGeminiBaseUrl().isBlank()
            ? properties.getGeminiBaseUrl().trim().replaceAll("/+$", "")
            : "https://generativelanguage.googleapis.com/v1beta";
        this.restClient = RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(requestFactory)
            .build();
    }

    @Override
    public boolean isConfigured() {
        return properties.isEnabled()
            && properties.getGeminiApiKey() != null
            && !properties.getGeminiApiKey().isBlank();
    }

    @Override
    public String modelName() {
        String model = properties.getGeminiModel();
        return (model != null && !model.isBlank()) ? model.trim() : "gemini-2.5-flash";
    }

    @Override
    public LlmResponse generateJson(String systemPrompt, String userText, List<InlineImage> images) {
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(Map.of("text", userText != null ? userText : ""));
        if (images != null) {
            int count = 0;
            for (InlineImage img : images) {
                if (count >= MAX_INLINE_IMAGES) {
                    break;
                }
                if (img != null
                    && img.dataBase64() != null && !img.dataBase64().isBlank()
                    && img.mimeType() != null && !img.mimeType().isBlank()) {
                    parts.add(Map.of(
                        "inlineData", Map.of(
                            "mimeType", img.mimeType(),
                            "data", img.dataBase64()
                        )
                    ));
                    count++;
                }
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
        body.put("generationConfig", Map.of(
            "temperature", 0.25,
            "responseMimeType", "application/json"
        ));

        JsonNode data = callGenerateContent(body);
        return parseResponse(data);
    }

    @Override
    public LlmResponse generateWithTools(
        String systemPrompt,
        List<Map<String, Object>> messages,
        List<Map<String, Object>> toolDeclarations
    ) {
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.35);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        body.put("contents", messages != null ? messages : List.of());
        body.put("generationConfig", generationConfig);

        if (toolDeclarations != null && !toolDeclarations.isEmpty()) {
            body.put("tools", List.of(Map.of("functionDeclarations", toolDeclarations)));
        } else {
            generationConfig.put("responseMimeType", "application/json");
        }

        JsonNode data = callGenerateContent(body);
        return parseResponse(data);
    }

    private JsonNode callGenerateContent(Map<String, Object> body) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException(
                "AI_SERVICE_UNAVAILABLE",
                "Dịch vụ AI tạm thời chưa được bật hoặc chưa sẵn sàng"
            );
        }
        try {
            String raw = restClient.post()
                .uri("/models/{model}:generateContent", modelName())
                .header(API_KEY_HEADER, properties.getGeminiApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
            if (raw == null || raw.isBlank()) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(raw);
        } catch (RestClientResponseException ex) {
            throw new ServiceUnavailableException(
                "AI_PROVIDER_ERROR",
                "Gemini API trả về lỗi HTTP " + ex.getStatusCode().value()
            );
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                "AI_PROVIDER_ERROR",
                "Không thể kết nối tới dịch vụ Gemini AI"
            );
        }
    }

    private LlmResponse parseResponse(JsonNode data) {
        if (data == null) {
            return new LlmResponse("", List.of());
        }
        JsonNode candidates = data.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            return new LlmResponse("", List.of());
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray()) {
            return new LlmResponse("", List.of());
        }

        List<String> texts = new ArrayList<>();
        List<LlmToolCall> toolCalls = new ArrayList<>();
        for (JsonNode part : parts) {
            if (part == null || !part.isObject()) {
                continue;
            }
            JsonNode textNode = part.get("text");
            if (textNode != null && !textNode.isNull()) {
                String t = textNode.asString();
                if (t != null && !t.isEmpty()) {
                    texts.add(t);
                }
            }
            JsonNode fnNode = part.get("functionCall");
            if (fnNode != null && fnNode.isObject()) {
                String name = fnNode.path("name").asString("").trim();
                if (!name.isEmpty()) {
                    Map<String, Object> args = Map.of();
                    JsonNode argsNode = fnNode.get("args");
                    if (argsNode != null && argsNode.isObject()) {
                        args = objectMapper.convertValue(argsNode, new TypeReference<Map<String, Object>>() {});
                    }
                    toolCalls.add(new LlmToolCall(name, args != null ? args : Map.of()));
                }
            }
        }
        return new LlmResponse(String.join("\n", texts).trim(), toolCalls);
    }
}
