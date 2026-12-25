package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderLifecycleService;
import com.dipxinh.sales.internal.application.service.SaleOrderQueryService;
import com.dipxinh.sales.internal.web.dto.ReportSaleTransferRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/me/sale-orders")
public class CustomerSaleOrderController {

    private final SaleOrderQueryService queryService;
    private final SaleOrderLifecycleService lifecycleService;

    public CustomerSaleOrderController(
        SaleOrderQueryService queryService,
        SaleOrderLifecycleService lifecycleService
    ) {
        this.queryService = queryService;
        this.lifecycleService = lifecycleService;
    }

    @GetMapping
    public ResponseEntity<List<SaleOrderResponse>> listMyOrders(
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(queryService.listMyOrders(principal.userId()));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SaleOrderResponse> getMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(queryService.getMyOrder(orderId, principal.userId()));
    }

    @PostMapping("/{orderId}/report-transfer")
    public ResponseEntity<SaleOrderResponse> reportTransfer(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) ReportSaleTransferRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.reportTransfer(orderId, principal.userId(), request));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SaleOrderResponse> cancelMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody(required = false) java.util.Map<String, String> body
    ) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(lifecycleService.cancelMyPendingOrder(orderId, principal.userId(), reason));
    }
}
