package com.dipxinh.sales.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.sales.internal.application.service.SaleOrderService;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.sales.internal.web.dto.StorefrontSaleCheckoutRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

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
        @Valid @RequestBody StorefrontSaleCheckoutRequest request
    ) {
        return ResponseEntity.ok(saleOrderService.checkoutStorefront(slug, principal.userId(), request, idempotencyKey));
    }
}
