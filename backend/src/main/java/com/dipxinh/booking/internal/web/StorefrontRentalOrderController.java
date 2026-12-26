package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.RentalOrderCreationService;
import com.dipxinh.booking.internal.application.service.RentalOrderLifecycleService;
import com.dipxinh.booking.internal.application.service.RentalOrderQueryService;
import com.dipxinh.booking.internal.web.dto.CreateStorefrontRentalOrderRequest;
import com.dipxinh.booking.internal.web.dto.PublicCancelOrderRequest;
import com.dipxinh.booking.internal.web.dto.PublicReportTransferRequest;
import com.dipxinh.booking.internal.web.dto.PublicTrackOrderRequest;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.shared.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/rental-orders")
public class StorefrontRentalOrderController {

    private final RentalOrderCreationService creationService;
    private final RentalOrderLifecycleService lifecycleService;
    private final RentalOrderQueryService queryService;

    public StorefrontRentalOrderController(
        RentalOrderCreationService creationService,
        RentalOrderLifecycleService lifecycleService,
        RentalOrderQueryService queryService
    ) {
        this.creationService = creationService;
        this.lifecycleService = lifecycleService;
        this.queryService = queryService;
    }

    @PostMapping
    public ResponseEntity<RentalOrderResponse> createOrder(
        @PathVariable String slug,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateStorefrontRentalOrderRequest request,
        HttpServletRequest httpRequest
    ) {
        UUID userId = principal != null ? principal.userId() : null;
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(creationService.createStorefrontOrder(
                slug, userId, request, idempotencyKey,
                ClientIpResolver.resolve(httpRequest.getHeader("X-Forwarded-For"), httpRequest.getRemoteAddr())
            ));
    }

    @PostMapping("/track")
    public ResponseEntity<RentalOrderResponse> trackOrder(
        @PathVariable String slug,
        @Valid @RequestBody PublicTrackOrderRequest request
    ) {
        return ResponseEntity.ok(queryService.trackPublicOrder(slug, request));
    }

    @PostMapping("/{publicCode}/report-transfer")
    public ResponseEntity<RentalOrderResponse> reportPublicTransfer(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicReportTransferRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.reportPublicTransfer(slug, publicCode, request));
    }

    @PostMapping("/{publicCode}/cancel")
    public ResponseEntity<RentalOrderResponse> cancelPublicOrder(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicCancelOrderRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.cancelPublicPendingOrder(slug, publicCode, request));
    }
}
