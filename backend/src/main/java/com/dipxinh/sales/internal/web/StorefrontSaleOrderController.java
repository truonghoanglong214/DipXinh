package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderCreationService;
import com.dipxinh.sales.internal.application.service.SaleOrderLifecycleService;
import com.dipxinh.sales.internal.application.service.SaleOrderQueryService;
import com.dipxinh.sales.internal.web.dto.PublicSaleCancelRequest;
import com.dipxinh.sales.internal.web.dto.PublicSaleReportTransferRequest;
import com.dipxinh.sales.internal.web.dto.PublicSaleTrackRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.sales.internal.web.dto.StorefrontSaleCheckoutRequest;
import com.dipxinh.shared.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/sale-orders")
public class StorefrontSaleOrderController {

    private final SaleOrderCreationService creationService;
    private final SaleOrderLifecycleService lifecycleService;
    private final SaleOrderQueryService queryService;

    public StorefrontSaleOrderController(
        SaleOrderCreationService creationService,
        SaleOrderLifecycleService lifecycleService,
        SaleOrderQueryService queryService
    ) {
        this.creationService = creationService;
        this.lifecycleService = lifecycleService;
        this.queryService = queryService;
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
            creationService.checkoutStorefront(
                slug, userId, request, idempotencyKey,
                ClientIpResolver.resolve(httpRequest.getHeader("X-Forwarded-For"), httpRequest.getRemoteAddr())
            )
        );
    }

    @PostMapping("/track")
    public ResponseEntity<SaleOrderResponse> trackOrder(
        @PathVariable String slug,
        @Valid @RequestBody PublicSaleTrackRequest request
    ) {
        return ResponseEntity.ok(queryService.trackPublicOrder(slug, request));
    }

    @PostMapping("/{publicCode}/report-transfer")
    public ResponseEntity<SaleOrderResponse> reportPublicTransfer(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicSaleReportTransferRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.reportPublicTransfer(slug, publicCode, request));
    }

    @PostMapping("/{publicCode}/cancel")
    public ResponseEntity<SaleOrderResponse> cancelPublicOrder(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicSaleCancelRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.cancelPublicPendingOrder(slug, publicCode, request));
    }
}
