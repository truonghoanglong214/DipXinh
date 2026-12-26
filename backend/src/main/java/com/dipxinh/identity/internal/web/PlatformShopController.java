package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.PlatformShopService;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.CreatePlatformPlanRequest;
import com.dipxinh.identity.internal.web.dto.ExtendSubscriptionRequest;
import com.dipxinh.identity.internal.web.dto.PlatformPlanResponse;
import com.dipxinh.identity.internal.web.dto.PlatformShopResponse;
import com.dipxinh.identity.internal.web.dto.UpdatePlatformPlanRequest;
import com.dipxinh.identity.internal.web.dto.UpdateShopPlanRequest;
import com.dipxinh.identity.internal.web.dto.UpdateShopStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/platform")
public class PlatformShopController {

    private final PlatformShopService platformShopService;

    public PlatformShopController(PlatformShopService platformShopService) {
        this.platformShopService = platformShopService;
    }

    @GetMapping("/shops")
    public ResponseEntity<List<PlatformShopResponse>> listShops(
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var response = platformShopService.listAllShops(principal.userId()).stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/shops/{shopId}/status")
    public ResponseEntity<PlatformShopResponse> updateShopStatus(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdateShopStatusRequest request
    ) {
        var updated = platformShopService.updateShopStatus(shopId, principal.userId(), request.status(), request.reason());
        return ResponseEntity.ok(toResponse(updated));
    }

    @GetMapping("/plans")
    public ResponseEntity<List<PlatformPlanResponse>> listPlans(
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var plans = platformShopService.listPlans(principal.userId()).stream()
            .map(p -> new PlatformPlanResponse(
                p.id(),
                p.code(),
                p.name(),
                p.staffLimit(),
                p.productLimit(),
                p.pricePerMonth(),
                p.isActive()
            ))
            .toList();
        return ResponseEntity.ok(plans);
    }

    @PostMapping("/plans")
    public ResponseEntity<PlatformPlanResponse> createPlan(
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody CreatePlatformPlanRequest request
    ) {
        var created = platformShopService.createPlan(
            principal.userId(),
            request.code(),
            request.name(),
            request.staffLimit(),
            request.productLimit(),
            request.pricePerMonth(),
            request.isActive()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(toPlanResponse(created));
    }

    @PutMapping("/plans/{planId}")
    public ResponseEntity<PlatformPlanResponse> updatePlan(
        @PathVariable UUID planId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdatePlatformPlanRequest request
    ) {
        var updated = platformShopService.updatePlan(
            planId,
            principal.userId(),
            request.name(),
            request.staffLimit(),
            request.productLimit(),
            request.pricePerMonth(),
            request.isActive()
        );
        return ResponseEntity.ok(toPlanResponse(updated));
    }

    @PostMapping("/shops/{shopId}/plan")
    public ResponseEntity<PlatformShopResponse> updateShopPlan(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdateShopPlanRequest request
    ) {
        var updated = platformShopService.updateShopPlan(
            shopId,
            principal.userId(),
            request.planCode(),
            request.reason()
        );
        return ResponseEntity.ok(toResponse(updated));
    }

    @PostMapping("/shops/{shopId}/subscription/extend")
    public ResponseEntity<PlatformShopResponse> extendShopSubscription(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody ExtendSubscriptionRequest request
    ) {
        var updated = platformShopService.extendShopSubscription(
            shopId,
            principal.userId(),
            request.addMonths(),
            request.newEndsAt(),
            request.status(),
            request.reason()
        );
        return ResponseEntity.ok(toResponse(updated));
    }

    private PlatformPlanResponse toPlanResponse(com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort.SaasPlanInfo p) {
        return new PlatformPlanResponse(
            p.id(),
            p.code(),
            p.name(),
            p.staffLimit(),
            p.productLimit(),
            p.pricePerMonth(),
            p.isActive()
        );
    }

    private PlatformShopResponse toResponse(PlatformShopService.PlatformShopSummary item) {
        return new PlatformShopResponse(
            item.id(),
            item.slug(),
            item.name(),
            item.status(),
            item.ownerUserId(),
            item.ownerEmail(),
            item.ownerDisplayName(),
            item.planCode(),
            item.subscriptionStatus(),
            item.subscriptionEndsAt(),
            item.staffUsed(),
            item.staffLimit(),
            item.productUsed(),
            item.productLimit(),
            item.createdAt(),
            item.quotaWarnings()
        );
    }
}
