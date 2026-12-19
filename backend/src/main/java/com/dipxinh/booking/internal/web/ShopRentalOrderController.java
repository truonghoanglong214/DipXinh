package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.RentalBookingService;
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

    private final RentalBookingService rentalBookingService;

    public ShopRentalOrderController(RentalBookingService rentalBookingService) {
        this.rentalBookingService = rentalBookingService;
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
            rentalBookingService.listShopOrders(shopId, principal.userId(), status, search, customerId, page, size)
        );
    }

    @GetMapping("/rental-orders/{orderId}")
    public ResponseEntity<RentalOrderResponse> getOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(
            rentalBookingService.getShopOrderDetail(shopId, orderId, principal.userId())
        );
    }

    @PostMapping("/rental-orders/walk-in")
    public ResponseEntity<RentalOrderResponse> createWalkIn(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateWalkInRentalOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(rentalBookingService.createWalkInOrder(shopId, principal.userId(), request, idempotencyKey));
    }

    @PostMapping("/rental-orders/{orderId}/confirm-advance")
    public ResponseEntity<RentalOrderResponse> confirmAdvance(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) ConfirmAdvanceRequest request
    ) {
        return ResponseEntity.ok(
            rentalBookingService.confirmAdvance(shopId, orderId, principal.userId(), request, idempotencyKey)
        );
    }

    @PostMapping("/rental-orders/{orderId}/handover")
    public ResponseEntity<RentalOrderResponse> handover(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) HandoverOrderRequest request
    ) {
        return ResponseEntity.ok(
            rentalBookingService.handoverOrder(shopId, orderId, principal.userId(), request, idempotencyKey)
        );
    }

    @PostMapping("/rental-orders/{orderId}/return-and-settle")
    public ResponseEntity<RentalOrderResponse> returnAndSettle(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody(required = false) ReturnAndSettleRequest request
    ) {
        return ResponseEntity.ok(
            rentalBookingService.returnAndSettleOrder(shopId, orderId, principal.userId(), request, idempotencyKey)
        );
    }

    @PostMapping("/rental-orders/{orderId}/release-buffer-early")
    public ResponseEntity<RentalOrderResponse> releaseBufferEarly(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(
            rentalBookingService.releaseBufferEarly(shopId, orderId, principal.userId())
        );
    }

    @PostMapping("/rental-orders/{orderId}/cancel")
    public ResponseEntity<RentalOrderResponse> cancelOrder(
        @PathVariable UUID shopId,
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) CancelOrderRequest request
    ) {
        return ResponseEntity.ok(
            rentalBookingService.cancelOrder(shopId, orderId, principal.userId(), request)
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
            rentalBookingService.rejectTransfer(shopId, orderId, principal.userId(), request != null ? request.reason() : null)
        );
    }

    @GetMapping("/customers")
    public ResponseEntity<List<CustomerSummaryResponse>> searchCustomers(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(
            rentalBookingService.searchCustomers(shopId, principal.userId(), q)
        );
    }

    @PutMapping("/customers/{customerId}")
    public ResponseEntity<CustomerSummaryResponse> updateCustomer(
        @PathVariable UUID shopId,
        @PathVariable UUID customerId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody UpdateCustomerRequest request
    ) {
        return ResponseEntity.ok(
            rentalBookingService.updateCustomerProfile(shopId, customerId, principal.userId(), request)
        );
    }
}
