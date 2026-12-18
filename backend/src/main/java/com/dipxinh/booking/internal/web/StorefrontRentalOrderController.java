package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.RentalBookingService;
import com.dipxinh.booking.internal.web.dto.CreateStorefrontRentalOrderRequest;
import com.dipxinh.booking.internal.web.dto.PublicCancelOrderRequest;
import com.dipxinh.booking.internal.web.dto.PublicReportTransferRequest;
import com.dipxinh.booking.internal.web.dto.PublicTrackOrderRequest;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.identity.api.AuthenticatedUser;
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

    private final RentalBookingService rentalBookingService;

    public StorefrontRentalOrderController(RentalBookingService rentalBookingService) {
        this.rentalBookingService = rentalBookingService;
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
            .body(rentalBookingService.createStorefrontOrder(slug, userId, request, idempotencyKey, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/track")
    public ResponseEntity<RentalOrderResponse> trackOrder(
        @PathVariable String slug,
        @Valid @RequestBody PublicTrackOrderRequest request
    ) {
        return ResponseEntity.ok(rentalBookingService.trackPublicOrder(slug, request));
    }

    @PostMapping("/{publicCode}/report-transfer")
    public ResponseEntity<RentalOrderResponse> reportPublicTransfer(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicReportTransferRequest request
    ) {
        return ResponseEntity.ok(rentalBookingService.reportPublicTransfer(slug, publicCode, request));
    }

    @PostMapping("/{publicCode}/cancel")
    public ResponseEntity<RentalOrderResponse> cancelPublicOrder(
        @PathVariable String slug,
        @PathVariable String publicCode,
        @Valid @RequestBody PublicCancelOrderRequest request
    ) {
        return ResponseEntity.ok(rentalBookingService.cancelPublicPendingOrder(slug, publicCode, request));
    }
}
