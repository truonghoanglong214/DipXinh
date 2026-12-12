package com.dipxinh.inventory.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.inventory.internal.application.service.InventoryService;
import com.dipxinh.inventory.internal.web.dto.AdjustRentalStockRequest;
import com.dipxinh.inventory.internal.web.dto.AdjustSaleStockRequest;
import com.dipxinh.inventory.internal.web.dto.InventoryMovementResponse;
import com.dipxinh.inventory.internal.web.dto.InventoryRowResponse;
import com.dipxinh.inventory.internal.web.dto.RentalStockResponse;
import com.dipxinh.inventory.internal.web.dto.SaleStockResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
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
        @RequestBody AdjustRentalStockRequest request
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
        @RequestBody AdjustSaleStockRequest request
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
}
