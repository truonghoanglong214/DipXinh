package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderService;
import com.dipxinh.sales.internal.web.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/sale-orders")
public class ShopSaleOrderController {

    private final SaleOrderService saleOrderService;

    public ShopSaleOrderController(SaleOrderService saleOrderService) {
        this.saleOrderService = saleOrderService;
    }

    @GetMapping
    public ResponseEntity<List<SaleOrderResponse>> listOrders(
        @PathVariable UUID shopId,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) UUID customerId,
        @RequestParam(required = false) Integer page,
        @RequestParam(required = false) Integer size,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(saleOrderService.listShopOrders(shopId, principal.userId(), status, q, customerId, page, size));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SaleOrderResponse> getOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(saleOrderService.getShopOrder(shopId, orderId, principal.userId()));
    }

    @PostMapping("/pos")
    public ResponseEntity<SaleOrderResponse> createPosSale(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody PosSaleRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.createPosSale(shopId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/{orderId}/confirm-payment")
    public ResponseEntity<SaleOrderResponse> confirmPayment(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) ConfirmSalePaymentRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.confirmPayment(shopId, orderId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/{orderId}/complete")
    public ResponseEntity<SaleOrderResponse> completeOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(saleOrderService.completeOrder(shopId, orderId, principal.userId()));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SaleOrderResponse> cancelOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) CancelSaleOrderRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.cancelOrder(shopId, orderId, principal.userId(), request));
    }
}
