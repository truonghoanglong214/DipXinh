package com.dipxinh.inventory.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.inventory.internal.application.service.InventoryService;
import com.dipxinh.inventory.internal.application.service.RentalUnitService;
import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import com.dipxinh.inventory.internal.web.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}")
public class InventoryController {

    private final InventoryService inventoryService;
    private final RentalUnitService rentalUnitService;

    public InventoryController(InventoryService inventoryService, RentalUnitService rentalUnitService) {
        this.inventoryService = inventoryService;
        this.rentalUnitService = rentalUnitService;
    }

    @GetMapping("/inventory")
    public ResponseEntity<List<InventoryRowResponse>> listInventory(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var response = inventoryService.listShopInventory(shopId, principal.userId()).stream()
            .map(row -> new InventoryRowResponse(
                row.productId(),
                row.productSku(),
                row.productTitle(),
                row.supportsRental(),
                row.supportsSale(),
                row.variantId(),
                row.variantSku(),
                row.sizeLabel(),
                row.colorLabel(),
                row.rentalBasePrice(),
                row.rentalBaseDays(),
                row.rentalExtraDayPrice(),
                row.securityDepositAmount(),
                row.salePrice(),
                new RentalStockResponse(
                    row.rentalStock().shopId(),
                    row.rentalStock().variantId(),
                    row.rentalStock().quantityTotal(),
                    row.rentalStock().quantityMaintenance(),
                    row.rentalStock().usableQuantity()
                ),
                new SaleStockResponse(
                    row.saleStock().shopId(),
                    row.saleStock().variantId(),
                    row.saleStock().quantityOnHand(),
                    row.saleStock().quantityReserved(),
                    row.saleStock().availableQuantity()
                )
            ))
            .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/variants/{variantId}/rental-stock/adjust")
    public ResponseEntity<RentalStockResponse> adjustRentalStock(
        @PathVariable UUID shopId,
        @PathVariable UUID variantId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody AdjustRentalStockRequest request
    ) {
        var updated = inventoryService.adjustRentalStock(
            shopId,
            variantId,
            principal.userId(),
            request.totalDelta(),
            request.maintenanceDelta(),
            request.reason()
        );
        return ResponseEntity.ok(new RentalStockResponse(
            updated.shopId(),
            updated.variantId(),
            updated.quantityTotal(),
            updated.quantityMaintenance(),
            updated.usableQuantity()
        ));
    }

    @PostMapping("/variants/{variantId}/sale-stock/adjust")
    public ResponseEntity<SaleStockResponse> adjustSaleStock(
        @PathVariable UUID shopId,
        @PathVariable UUID variantId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody AdjustSaleStockRequest request
    ) {
        var updated = inventoryService.adjustSaleStock(
            shopId,
            variantId,
            principal.userId(),
            request.quantityDelta(),
            request.reason()
        );
        return ResponseEntity.ok(new SaleStockResponse(
            updated.shopId(),
            updated.variantId(),
            updated.quantityOnHand(),
            updated.quantityReserved(),
            updated.availableQuantity()
        ));
    }

    @GetMapping("/inventory/movements")
    public ResponseEntity<List<InventoryMovementResponse>> listMovements(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) UUID variantId
    ) {
        var response = inventoryService.listMovements(shopId, principal.userId(), variantId).stream()
            .map(m -> new InventoryMovementResponse(
                m.id(),
                m.shopId(),
                m.variantId(),
                m.movementType(),
                m.quantityDelta(),
                m.reason(),
                m.actorUserId(),
                m.recordedAt()
            ))
            .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/rental-units")
    public ResponseEntity<List<RentalUnitResponse>> listRentalUnits(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) UUID variantId,
        @RequestParam(required = false) RentalUnitCondition condition
    ) {
        return ResponseEntity.ok(
            rentalUnitService.listUnits(shopId, principal.userId(), variantId, condition)
        );
    }

    @GetMapping("/rental-units/schedule")
    public ResponseEntity<RentalUnitScheduleResponse> getRentalUnitSchedule(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) java.time.Instant from,
        @RequestParam(required = false) java.time.Instant to,
        @RequestParam(required = false) UUID variantId
    ) {
        return ResponseEntity.ok(
            rentalUnitService.getUnitSchedule(shopId, principal.userId(), from, to, variantId)
        );
    }

    @PostMapping("/rental-units")
    public ResponseEntity<List<RentalUnitResponse>> createRentalUnits(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody CreateRentalUnitRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
            rentalUnitService.createUnits(
                shopId,
                principal.userId(),
                request.variantId(),
                request.count(),
                request.unitCodePrefix(),
                request.initialCondition()
            )
        );
    }

    @PatchMapping("/rental-units/{unitId}/condition")
    public ResponseEntity<RentalUnitResponse> updateRentalUnitCondition(
        @PathVariable UUID shopId,
        @PathVariable UUID unitId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody UpdateRentalUnitConditionRequest request
    ) {
        return ResponseEntity.ok(
            rentalUnitService.updateCondition(
                shopId,
                principal.userId(),
                unitId,
                request.physicalCondition(),
                request.actualReadyAt()
            )
        );
    }

    @PostMapping("/rental-units/{unitId}/mark-ready")
    public ResponseEntity<RentalUnitResponse> markRentalUnitReady(
        @PathVariable UUID shopId,
        @PathVariable UUID unitId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(
            rentalUnitService.markReadyFromCleaning(shopId, principal.userId(), unitId)
        );
    }

    @DeleteMapping("/rental-units/{unitId}")
    public ResponseEntity<Void> retireRentalUnit(
        @PathVariable UUID shopId,
        @PathVariable UUID unitId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        rentalUnitService.retireUnit(shopId, principal.userId(), unitId);
        return ResponseEntity.noContent().build();
    }
}
