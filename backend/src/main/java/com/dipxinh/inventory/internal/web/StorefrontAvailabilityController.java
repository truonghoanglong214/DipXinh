package com.dipxinh.inventory.internal.web;

import com.dipxinh.inventory.internal.application.service.RentalAvailabilityService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/products/{productId}")
public class StorefrontAvailabilityController {

    private final RentalAvailabilityService availabilityService;

    public StorefrontAvailabilityController(RentalAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @GetMapping("/rental-availability")
    public ResponseEntity<RentalAvailabilityService.ProductRentalAvailability> checkRentalAvailability(
        @PathVariable String slug,
        @PathVariable UUID productId,
        @RequestParam Instant pickupAt,
        @RequestParam Instant returnDueAt
    ) {
        return ResponseEntity.ok(
            availabilityService.checkProductAvailability(slug, productId, pickupAt, returnDueAt)
        );
    }

    @GetMapping("/rental-calendar")
    public ResponseEntity<RentalAvailabilityService.ProductRentalCalendar> getRentalCalendar(
        @PathVariable String slug,
        @PathVariable UUID productId,
        @RequestParam(required = false) Instant from,
        @RequestParam(required = false) Instant to
    ) {
        return ResponseEntity.ok(
            availabilityService.getProductRentalCalendar(slug, productId, from, to)
        );
    }
}
