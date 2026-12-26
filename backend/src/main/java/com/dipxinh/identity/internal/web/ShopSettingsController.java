package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.ShopSettingsService;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.ShopSettingsResponse;
import com.dipxinh.identity.internal.web.dto.ShopSubscriptionQuotaResponse;
import com.dipxinh.identity.internal.web.dto.UpdateShopSettingsRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}")
public class ShopSettingsController {

    private final ShopSettingsService shopSettingsService;

    public ShopSettingsController(ShopSettingsService shopSettingsService) {
        this.shopSettingsService = shopSettingsService;
    }

    @GetMapping("/settings")
    public ResponseEntity<ShopSettingsResponse> getSettings(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(toResponse(shopSettingsService.getSettings(shopId, principal.userId())));
    }

    @RequestMapping(value = "/settings", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<ShopSettingsResponse> updateSettings(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdateShopSettingsRequest request
    ) {
        var updated = shopSettingsService.updateSettings(
            shopId,
            principal.userId(),
            new ShopSettingsService.UpdateShopSettingsCommand(
                request.currency(),
                request.timeZone(),
                request.storeEnabled(),
                request.storefrontTheme(),
                request.businessHours(),
                request.bankAccountInfo(),
                request.postReturnBufferHours(),
                request.lateReturnGraceMinutes(),
                request.verificationHoldHours(),
                request.codConfirmationHours(),
                request.pickupNoShowHours(),
                request.saleReturnWindowDays(),
                request.shippingFee(),
                request.freeShippingThreshold(),
                request.aiStylistEnabled(),
                request.aiStylistPersona()
            )
        );
        return ResponseEntity.ok(toResponse(updated));
    }

    @GetMapping("/subscription")
    public ResponseEntity<ShopSubscriptionQuotaResponse> getSubscriptionQuota(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var quota = shopSettingsService.getSubscriptionQuota(shopId, principal.userId());
        return ResponseEntity.ok(new ShopSubscriptionQuotaResponse(
            quota.planCode(),
            quota.planName(),
            quota.status(),
            quota.startsAt(),
            quota.endsAt(),
            quota.staffLimit(),
            quota.productLimit(),
            quota.staffUsed(),
            quota.productUsed()
        ));
    }

    private ShopSettingsResponse toResponse(ShopSettings s) {
        return new ShopSettingsResponse(
            s.shopId(),
            s.currency(),
            s.timeZone(),
            s.storeEnabled(),
            s.storefrontTheme(),
            s.businessHours(),
            s.bankAccountInfo(),
            s.postReturnBufferHours(),
            s.lateReturnGraceMinutes(),
            s.verificationHoldHours(),
            s.codConfirmationHours(),
            s.pickupNoShowHours(),
            s.saleReturnWindowDays(),
            s.shippingFee(),
            s.freeShippingThreshold(),
            s.aiStylistEnabled(),
            s.aiStylistPersona(),
            s.aiMonthlyTurnLimit()
        );
    }
}
