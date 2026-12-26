package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.CustomerProfileService;
import com.dipxinh.booking.internal.application.service.RentalOrderCreationService;
import com.dipxinh.booking.internal.application.service.RentalOrderLifecycleService;
import com.dipxinh.booking.internal.application.service.RentalOrderQueryService;
import com.dipxinh.booking.internal.web.dto.*;
import com.dipxinh.identity.api.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}")
public class ShopRentalOrderController {

    private final RentalOrderCreationService creationService;
    private final RentalOrderLifecycleService lifecycleService;
    private final RentalOrderQueryService queryService;
    private final CustomerProfileService customerProfileService;

    public ShopRentalOrderController(
        RentalOrderCreationService creationService,
        RentalOrderLifecycleService lifecycleService,
        RentalOrderQueryService queryService,
        CustomerProfileService customerProfileService
    ) {
        this.creationService = creationService;
        this.lifecycleService = lifecycleService;
        this.queryService = queryService;
        this.customerProfileService = customerProfileService;
    }

    @GetMapping("/rental-orders")
    public ResponseEntity<List<RentalOrderResponse>> listOrders(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) UUID customerId,
        @RequestParam(required = false) Integer page,
        @RequestParam(required = false) Integer size
    ) {
        return ResponseEntity.ok(
            queryService.listShopOrders(shopId, principal.userId(), status, search, customerId, page, size)
        );
    }

    @GetMapping("/rental-orders/{orderId}")
    public ResponseEntity<RentalOrderResponse> getOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(queryService.getShopOrderDetail(shopId, orderId, principal.userId()));
    }

    @PostMapping("/rental-orders/walk-in")
    public ResponseEntity<RentalOrderResponse> createWalkIn(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateWalkInRentalOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(creationService.createWalkInOrder(shopId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/confirm-advance")
    public ResponseEntity<RentalOrderResponse> confirmAdvance(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) ConfirmAdvanceRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.confirmAdvance(shopId, orderId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/handover")
    public ResponseEntity<RentalOrderResponse> handover(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) HandoverOrderRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.handoverOrder(shopId, orderId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/return-and-settle")
    public ResponseEntity<RentalOrderResponse> returnAndSettle(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) ReturnAndSettleRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.returnAndSettleOrder(shopId, orderId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/collect-debt")
    public ResponseEntity<RentalOrderResponse> collectDebt(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CollectDebtRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.collectDebt(shopId, orderId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/swap-variant")
    public ResponseEntity<RentalOrderResponse> swapVariant(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody SwapRentalVariantRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.swapVariant(shopId, orderId, principal.userId(), request));
    }

    @PostMapping("/rental-orders/{orderId}/release-buffer-early")
    public ResponseEntity<RentalOrderResponse> releaseBufferEarly(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(lifecycleService.releaseBufferEarly(shopId, orderId, principal.userId()));
    }

    @PostMapping("/rental-orders/{orderId}/cancel")
    public ResponseEntity<RentalOrderResponse> cancelOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) CancelOrderRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.cancelOrder(shopId, orderId, principal.userId(), request));
    }

    @PostMapping("/rental-orders/{orderId}/mark-no-show")
    public ResponseEntity<RentalOrderResponse> markNoShow(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) CancelOrderRequest request
    ) {
        return ResponseEntity.ok(
            lifecycleService.markNoShow(shopId, orderId, principal.userId(), request != null ? request.reason() : null)
        );
    }

    @PostMapping("/rental-orders/{orderId}/reject-transfer")
    public ResponseEntity<RentalOrderResponse> rejectTransfer(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) RejectTransferRequest request
    ) {
        return ResponseEntity.ok(
            lifecycleService.rejectTransfer(shopId, orderId, principal.userId(), request != null ? request.reason() : null)
        );
    }

    @GetMapping("/customers")
    public ResponseEntity<List<CustomerSummaryResponse>> searchCustomers(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(customerProfileService.searchCustomers(shopId, principal.userId(), q));
    }

    @PutMapping("/customers/{customerId}")
    public ResponseEntity<CustomerSummaryResponse> updateCustomer(
        @PathVariable UUID shopId,
        @PathVariable UUID customerId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody UpdateCustomerRequest request
    ) {
        return ResponseEntity.ok(customerProfileService.updateCustomerProfile(shopId, customerId, principal.userId(), request));
    }
}
