package com.dipxinh.support.internal.infrastructure.client;

import com.dipxinh.shared.exception.ServiceUnavailableException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsRequest;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsResult;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistCopilotRequest;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistCopilotResult;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistReplyRequest;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistReplyResult;
import com.dipxinh.support.internal.application.dto.AiClientDtos.TriageRequest;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.domain.AiTriageResult;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Component
public class RestAiServiceAdapter implements AiServicePort {

    private static final String HEADER_INTERNAL_KEY = "X-Internal-Service-Key";

    private final AiServiceProperties properties;
    private final RestClient restClient;

    public RestAiServiceAdapter(AiServiceProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        Duration timeout = Duration.ofSeconds(Math.max(3, properties.getTimeoutSeconds()));
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
            .baseUrl(properties.getBaseUrl() != null ? properties.getBaseUrl().replaceAll("/+$", "") : "http://localhost:8000")
            .requestFactory(factory)
            .build();
    }

    @Override
    public boolean isEnabled() {
        return properties.isEnabled()
            && properties.getInternalKey() != null
            && !properties.getInternalKey().isBlank();
    }

    @Override
    public AiTriageResult triageTicket(TriageRequest request) {
        ensureEnabled();
        return restClient.post()
            .uri("/internal/v1/triage/ticket")
            .header(HEADER_INTERNAL_KEY, properties.getInternalKey().trim())
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .body(AiTriageResult.class);
    }

    @Override
    public ShopInsightsResult generateShopInsights(ShopInsightsRequest request) {
        ensureEnabled();
        return restClient.post()
            .uri("/internal/v1/insights/shop")
            .header(HEADER_INTERNAL_KEY, properties.getInternalKey().trim())
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .body(ShopInsightsResult.class);
    }

    @Override
    public StylistReplyResult generateStylistReply(StylistReplyRequest request) {
        ensureEnabled();
        return restClient.post()
            .uri("/internal/v1/stylist/reply")
            .header(HEADER_INTERNAL_KEY, properties.getInternalKey().trim())
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .body(StylistReplyResult.class);
    }

    @Override
    public StylistCopilotResult generateCopilotDraft(StylistCopilotRequest request) {
        ensureEnabled();
        return restClient.post()
            .uri("/internal/v1/stylist/copilot")
            .header(HEADER_INTERNAL_KEY, properties.getInternalKey().trim())
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .body(StylistCopilotResult.class);
    }

    private void ensureEnabled() {
        if (!isEnabled()) {
            throw new ServiceUnavailableException("AI_SERVICE_UNAVAILABLE", "Dịch vụ AI tạm thời chưa được bật hoặc chưa sẵn sàng");
        }
    }
}
