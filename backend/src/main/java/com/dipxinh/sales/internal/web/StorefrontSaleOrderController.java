package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderService;
import com.dipxinh.sales.internal.web.dto.PublicSaleCancelRequest;
import com.dipxinh.sales.internal.web.dto.PublicSaleReportTransferRequest;
import com.dipxinh.sales.internal.web.dto.PublicSaleTrackRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.sales.internal.web.dto.StorefrontSaleCheckoutRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/sale-orders")
public class StorefrontSaleOrderController {

    private final SaleOrderService saleOrderService;

    public StorefrontSaleOrderController(SaleOrderService saleOrderService) {
        this.saleOrderService = saleOrderService;
    }

    @PostMapping("/checkout")
    public ResponseEntity<SaleOrderResponse> checkout(
        @PathVariable String slug,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody StorefrontSaleCheckoutRequest request,
        HttpServletRequest httpRequest
    ) {
        UUID userId = principal != null ? principal.userId() : null;
        return ResponseEntity.ok(
            saleOrderService.checkoutStorefront(slug, userId, request, idempotencyKey, httpRequest.getRemoteAddr())
        );
    }

    @PostMapping("/track")
    public ResponseEntity<SaleOrderResponse> trackOrder(
        @PathVariable String slug,
        @Valid @RequestBody PublicSaleTrackRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.trackPublicOrder(slug, request));
    }

    @PostMapping("/{publicCode}/report-transfer")
    public ResponseEntity<SaleOrderResponse> reportPublicTransfer(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicSaleReportTransferRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.reportPublicTransfer(slug, publicCode, request));
    }

    @PostMapping("/{publicCode}/cancel")
    public ResponseEntity<SaleOrderResponse> cancelPublicOrder(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicSaleCancelRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.cancelPublicPendingOrder(slug, publicCode, request));
    }
}
