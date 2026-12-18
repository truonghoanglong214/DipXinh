package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.PlatformShopService;
import com.dipxinh.identity.internal.web.dto.PlatformPlanResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/public/plans")
public class PublicPlanController {

    private final PlatformShopService platformShopService;

    public PublicPlanController(PlatformShopService platformShopService) {
        this.platformShopService = platformShopService;
    }

    @GetMapping
    public ResponseEntity<List<PlatformPlanResponse>> listPublicPlans() {
        var plans = platformShopService.listPublicActivePlans().stream()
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
}
