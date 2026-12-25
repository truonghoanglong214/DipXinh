package com.dipxinh.reporting.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.reporting.internal.application.service.PlatformReportingService;
import com.dipxinh.reporting.internal.application.service.PlatformSystemOpsService;
import com.dipxinh.reporting.internal.web.dto.PlatformOverviewResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.PlatformSystemDtos;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/platform")
public class PlatformReportingController {

    private final PlatformReportingService platformReportingService;
    private final PlatformSystemOpsService platformSystemOpsService;

    public PlatformReportingController(
        PlatformReportingService platformReportingService,
        PlatformSystemOpsService platformSystemOpsService
    ) {
        this.platformReportingService = platformReportingService;
        this.platformSystemOpsService = platformSystemOpsService;
    }

    @GetMapping("/reports/overview")
    public ResponseEntity<PlatformOverviewResponse> getOverview(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @RequestParam(defaultValue = "DAY") String granularity,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(platformReportingService.getOverview(principal.userId(), from, to, granularity));
    }

    @GetMapping("/reports/shops/{shopId}")
    public ResponseEntity<PlatformShopAnalyticsResponse> getShopAnalytics(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(platformReportingService.getShopAnalytics(principal.userId(), shopId, from, to));
    }

    @GetMapping("/system/outbox")
    public ResponseEntity<PlatformSystemDtos.OutboxSummaryResponse> getOutboxSummary(
        @RequestParam(defaultValue = "ALL") String status,
        @RequestParam(defaultValue = "50") int limit,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(platformSystemOpsService.getOutboxSummary(principal.userId(), status, limit));
    }

    @PostMapping("/system/outbox/{eventId}/retry")
    public ResponseEntity<Void> retryOutboxEvent(
        @PathVariable UUID eventId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        platformSystemOpsService.retryOutboxEvent(eventId, principal.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/system/test-email")
    public ResponseEntity<PlatformSystemDtos.SendTestEmailResponse> sendTestEmail(
        @Valid @RequestBody PlatformSystemDtos.SendTestEmailRequest request,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(platformSystemOpsService.sendTestEmail(principal.userId(), request.toEmail()));
    }

    @GetMapping("/system/audit-logs")
    public ResponseEntity<List<PlatformSystemDtos.AuditLogItem>> getAuditLogs(
        @RequestParam(defaultValue = "50") int limit,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(platformSystemOpsService.getAuditLogs(principal.userId(), limit));
    }
}
