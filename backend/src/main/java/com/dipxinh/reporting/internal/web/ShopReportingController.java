package com.dipxinh.reporting.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.reporting.internal.application.service.ShopCashflowLedgerService;
import com.dipxinh.reporting.internal.application.service.ShopReportingService;
import com.dipxinh.reporting.internal.web.dto.CashflowLedgerResponse;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;
import com.dipxinh.reporting.internal.web.dto.TodayDeskResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/reports")
public class ShopReportingController {

    private final ShopReportingService reportingService;
    private final ShopCashflowLedgerService cashflowLedgerService;

    public ShopReportingController(
        ShopReportingService reportingService,
        ShopCashflowLedgerService cashflowLedgerService
    ) {
        this.reportingService = reportingService;
        this.cashflowLedgerService = cashflowLedgerService;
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

    @GetMapping("/analytics")
    public ResponseEntity<ShopAnalyticsResponse> getAnalytics(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @RequestParam(defaultValue = "DAY") String granularity,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(
            reportingService.getAnalytics(shopId, principal.userId(), from, to, granularity)
        );
    }

    @GetMapping("/cashflow-ledger")
    public ResponseEntity<CashflowLedgerResponse> getCashflowLedger(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @RequestParam(defaultValue = "ALL") String type,
        @RequestParam(defaultValue = "ALL") String method,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "25") int size,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(
            cashflowLedgerService.getLedger(shopId, principal.userId(), from, to, type, method, q, page, size)
        );
    }

    @GetMapping("/cashflow-ledger/export")
    public ResponseEntity<byte[]> exportCashflowLedger(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @RequestParam(defaultValue = "ALL") String type,
        @RequestParam(defaultValue = "ALL") String method,
        @RequestParam(required = false) String q,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var payload = cashflowLedgerService.exportCsv(shopId, principal.userId(), from, to, type, method, q);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename() + "\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .body(payload.bytes());
    }

    @GetMapping("/today-desk")
    public ResponseEntity<TodayDeskResponse> getTodayDesk(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(reportingService.getTodayDesk(shopId, principal.userId()));
    }
}
