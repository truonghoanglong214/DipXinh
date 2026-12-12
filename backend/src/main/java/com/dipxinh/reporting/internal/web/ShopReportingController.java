package com.dipxinh.reporting.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.reporting.internal.application.service.ShopReportingService;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/reports")
public class ShopReportingController {

    private final ShopReportingService reportingService;

    public ShopReportingController(ShopReportingService reportingService) {
        this.reportingService = reportingService;
    }

    @GetMapping("/summary")
    public ResponseEntity<ShopReportSummaryResponse> getSummary(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(reportingService.getSummary(shopId, principal.userId(), from, to));
    }
}
