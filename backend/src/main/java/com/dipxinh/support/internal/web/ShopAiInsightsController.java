package com.dipxinh.support.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsResult;
import com.dipxinh.support.internal.application.service.ShopAiInsightsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/reports")
public class ShopAiInsightsController {

    private final ShopAiInsightsService insightsService;

    public ShopAiInsightsController(ShopAiInsightsService insightsService) {
        this.insightsService = insightsService;
    }

    @PostMapping("/ai-insights")
    public ResponseEntity<ShopInsightsResult> generateInsights(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(insightsService.generateInsights(shopId, principal.userId(), from, to));
    }
}
