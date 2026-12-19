package com.dipxinh.support.internal.application.dto;

import java.util.List;
import java.util.Map;

public final class AiClientDtos {
    private AiClientDtos() {}

    public record InlineImage(String mimeType, String dataBase64) {}

    public record TriageRequest(
        String ticketCode,
        String shopName,
        String category,
        String priority,
        String subject,
        String description,
        String pageUrl,
        Map<String, Object> diagnostics,
        List<InlineImage> images
    ) {}

    public record ShopInsightsRequest(
        String shopName,
        String fromDate,
        String toDate,
        Map<String, Object> analytics
    ) {}

    public record ShopInsightsResult(
        String headline,
        List<String> highlights,
        List<String> risks,
        List<String> recommendedActions,
        String model
    ) {}

    public record UploadedSupportMedia(String url, String contentType, long size) {}
}
