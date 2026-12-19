package com.dipxinh.inventory.internal.web;

import com.dipxinh.inventory.internal.application.service.InventoryService;
import com.dipxinh.inventory.internal.application.service.RentalAvailabilityService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/products/{productId}")
public class StorefrontAvailabilityController {

    private final RentalAvailabilityService availabilityService;
    private final InventoryService inventoryService;

    public StorefrontAvailabilityController(
        RentalAvailabilityService availabilityService,
        InventoryService inventoryService
    ) {
        this.availabilityService = availabilityService;
        this.inventoryService = inventoryService;
    }

    @GetMapping("/sale-availability")
    public ResponseEntity<InventoryService.ProductSaleAvailability> checkSaleAvailability(
        @PathVariable String slug,
        @PathVariable UUID productId
    ) {
        return ResponseEntity.ok(inventoryService.getStorefrontSaleAvailability(slug, productId));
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
