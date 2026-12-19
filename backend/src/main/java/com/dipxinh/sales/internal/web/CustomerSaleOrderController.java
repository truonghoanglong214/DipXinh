package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderService;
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

    private final SaleOrderService saleOrderService;

    public CustomerSaleOrderController(SaleOrderService saleOrderService) {
        this.saleOrderService = saleOrderService;
    }

    @GetMapping
    public ResponseEntity<List<SaleOrderResponse>> listMyOrders(
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(saleOrderService.listMyOrders(principal.userId()));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SaleOrderResponse> getMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(saleOrderService.getMyOrder(orderId, principal.userId()));
    }

    @PostMapping("/{orderId}/report-transfer")
    public ResponseEntity<SaleOrderResponse> reportTransfer(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) ReportSaleTransferRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.reportTransfer(orderId, principal.userId(), request));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SaleOrderResponse> cancelMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody(required = false) java.util.Map<String, String> body
    ) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(saleOrderService.cancelMyPendingOrder(orderId, principal.userId(), reason));
    }
}
