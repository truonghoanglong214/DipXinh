package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.internal.application.service.ShopService;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.CreateShopRequest;
import com.dipxinh.identity.internal.web.dto.ShopResponse;
import com.dipxinh.identity.internal.web.dto.StorefrontShopResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class ShopController {
    private final ShopService shopService;
    private final ShopDirectory shopDirectory;

    public ShopController(ShopService shopService, ShopDirectory shopDirectory)
    {
        this.shopService = shopService;
        this.shopDirectory = shopDirectory;
    }

    @PostMapping("/v1/shops")
    public ResponseEntity<ShopResponse> createShop(
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody CreateShopRequest request
        )
    {
        Shop shop = shopService.createShop(principal.userId(), request.name(), request.slug());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(shop));
    }

    @GetMapping("/v1/storefront/shops/{slug}")
    public ResponseEntity<StorefrontShopResponse> getBySlug(
        @PathVariable String slug
    )
    {
        return shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .map(info -> ResponseEntity.ok(new StorefrontShopResponse(
                info.id(),
                info.slug(),
                info.name(),
                "ACTIVE",
                info.timeZone(),
                info.storefrontTheme(),
                info.businessHours(),
                info.postReturnBufferHours(),
                info.lateReturnGraceMinutes(),
                info.shippingFee(),
                info.freeShippingThreshold()
            )))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private ShopResponse toResponse(Shop shop) {
        return new ShopResponse(
            shop.id(),
            shop.slug(),
            shop.name(),
            shop.status(),
            shop.ownerUserId(),
            shop.createdAt()
        );
    }
}
