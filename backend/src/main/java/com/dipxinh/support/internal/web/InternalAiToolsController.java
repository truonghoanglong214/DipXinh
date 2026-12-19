package com.dipxinh.support.internal.web;

import com.dipxinh.operations.api.FittingQueryApi;
import com.dipxinh.support.internal.application.dto.InternalAiDtos.*;
import com.dipxinh.support.internal.application.port.out.ShopDiagnosticsQueryPort;
import com.dipxinh.support.internal.application.service.InternalAiToolService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/internal/ai/shops/{shopId}")
public class InternalAiToolsController {

    public record CatalogSearchRequest(
        String query,
        String mode,
        BigDecimal maxBudget,
        String size,
        String color,
        Integer limit
    ) {}

    public record AvailabilityCheckRequest(
        List<UUID> variantIds,
        Instant pickupAt,
        Instant returnDueAt
    ) {}

    public record OrderLookupRequest(
        @NotBlank String orderCode,
        @NotBlank String phone
    ) {}

    private final InternalAiToolService internalAiToolService;

    public InternalAiToolsController(InternalAiToolService internalAiToolService) {
        this.internalAiToolService = internalAiToolService;
    }

    @GetMapping("/context")
    public ResponseEntity<ShopContextResult> getContext(@PathVariable UUID shopId) {
        return ResponseEntity.ok(internalAiToolService.getShopContext(shopId));
    }

    @PostMapping("/catalog/search")
    public ResponseEntity<List<CatalogSearchProductResult>> searchCatalog(
        @PathVariable UUID shopId,
        @RequestBody(required = false) CatalogSearchRequest request
    ) {
        CatalogSearchQuery query = request != null
            ? new CatalogSearchQuery(request.query(), request.mode(), request.maxBudget(), request.size(), request.color(), request.limit())
            : new CatalogSearchQuery(null, null, null, null, null, null);
        return ResponseEntity.ok(internalAiToolService.searchCatalog(shopId, query));
    }

    @PostMapping("/availability/check")
    public ResponseEntity<List<VariantAvailabilityResult>> checkAvailability(
        @PathVariable UUID shopId,
        @RequestBody AvailabilityCheckRequest request
    ) {
        return ResponseEntity.ok(internalAiToolService.checkAvailability(
            shopId,
            new AvailabilityCheckCommand(request.variantIds(), request.pickupAt(), request.returnDueAt())
        ));
    }

    @GetMapping("/fitting-slots")
    public ResponseEntity<FittingQueryApi.FittingSlotsDaySnapshot> getFittingSlots(
        @PathVariable UUID shopId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(internalAiToolService.getFittingSlots(shopId, date));
    }

    @PostMapping("/orders/lookup")
    public ResponseEntity<OrderLookupResult> lookupOrder(
        @PathVariable UUID shopId,
        @Valid @RequestBody OrderLookupRequest request
    ) {
        return ResponseEntity.ok(internalAiToolService.lookupOrder(shopId, request.orderCode(), request.phone()));
    }

    @GetMapping("/diagnostics")
    public ResponseEntity<ShopDiagnosticsQueryPort.ShopDiagnosticsSnapshot> getDiagnostics(@PathVariable UUID shopId) {
        return ResponseEntity.ok(internalAiToolService.getDiagnostics(shopId));
    }
}
