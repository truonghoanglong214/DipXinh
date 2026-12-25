package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.RentalOrderLifecycleService;
import com.dipxinh.booking.internal.application.service.RentalOrderQueryService;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.booking.internal.web.dto.ReportTransferRequest;
import com.dipxinh.identity.api.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/me/rental-orders")
public class CustomerRentalOrderController {

    private final RentalOrderQueryService queryService;
    private final RentalOrderLifecycleService lifecycleService;

    public CustomerRentalOrderController(
        RentalOrderQueryService queryService,
        RentalOrderLifecycleService lifecycleService
    ) {
        this.queryService = queryService;
        this.lifecycleService = lifecycleService;
    }

    @GetMapping
    public ResponseEntity<List<RentalOrderResponse>> listMyOrders(
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(queryService.listMyOrders(principal.userId()));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<RentalOrderResponse> getMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(queryService.getMyOrderDetail(orderId, principal.userId()));
    }

    @PostMapping("/{orderId}/report-transfer")
    public ResponseEntity<RentalOrderResponse> reportTransfer(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody(required = false) ReportTransferRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.reportTransfer(orderId, principal.userId(), request));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<RentalOrderResponse> cancelMyOrder(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody(required = false) java.util.Map<String, String> body
    ) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(lifecycleService.cancelMyPendingOrder(orderId, principal.userId(), reason));
    }
}
