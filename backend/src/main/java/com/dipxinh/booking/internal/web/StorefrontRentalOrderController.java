package com.dipxinh.booking.internal.web;

import com.dipxinh.booking.internal.application.service.RentalBookingService;
import com.dipxinh.booking.internal.web.dto.CreateStorefrontRentalOrderRequest;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.identity.api.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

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
        @Valid @RequestBody CreateStorefrontRentalOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(rentalBookingService.createStorefrontOrder(slug, principal.userId(), request, idempotencyKey));
    }
}
