package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.PlatformShopService;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.PlatformShopResponse;
import com.dipxinh.identity.internal.web.dto.UpdateShopStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/platform/shops")
public class PlatformShopController {

    private final PlatformShopService platformShopService;

    public PlatformShopController(PlatformShopService platformShopService) {
        this.platformShopService = platformShopService;
    }

    @GetMapping
    public ResponseEntity<List<PlatformShopResponse>> listShops(
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var response = platformShopService.listAllShops(principal.userId()).stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{shopId}/status")
    public ResponseEntity<PlatformShopResponse> updateShopStatus(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdateShopStatusRequest request
    ) {
        var updated = platformShopService.updateShopStatus(shopId, principal.userId(), request.status());
        return ResponseEntity.ok(toResponse(updated));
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
            item.staffUsed(),
            item.staffLimit(),
            item.productUsed(),
            item.productLimit(),
            item.createdAt()
        );
    }
}
