package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.internal.domain.InventoryMovement;
import com.dipxinh.inventory.internal.domain.RentalStock;
import com.dipxinh.inventory.internal.domain.SaleStock;
import com.dipxinh.inventory.internal.infrastructure.entity.InventoryMovementEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.SaleStockEntity;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataInventoryMovementRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalStockRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataSaleStockRepository;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class InventoryService {

    public record InventoryRow(
        UUID productId,
        String productSku,
        String productTitle,
        boolean supportsRental,
        boolean supportsSale,
        UUID variantId,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal securityDepositAmount,
        BigDecimal salePrice,
        RentalStock rentalStock,
        SaleStock saleStock
    ) {}

    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final SpringDataRentalStockRepository rentalStockRepository;
    private final SpringDataSaleStockRepository saleStockRepository;
    private final SpringDataInventoryMovementRepository movementRepository;
    private final Clock clock;

    public InventoryService(
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        SpringDataRentalStockRepository rentalStockRepository,
        SpringDataSaleStockRepository saleStockRepository,
        SpringDataInventoryMovementRepository movementRepository,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockRepository = rentalStockRepository;
        this.saleStockRepository = saleStockRepository;
        this.movementRepository = movementRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<InventoryRow> listShopInventory(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);

        List<CatalogQueryApi.VariantCatalogInfo> variants = catalogQueryApi.findAllVariantsByShop(shopId);

        Map<UUID, RentalStock> rentalByVariant = rentalStockRepository.findAllByIdShopId(shopId).stream()
            .collect(Collectors.toMap(
                e -> e.getId().getVariantId(),
                e -> new RentalStock(shopId, e.getId().getVariantId(), e.getQuantityTotal(), e.getQuantityMaintenance(), e.getVersion())
            ));

        Map<UUID, SaleStock> saleByVariant = saleStockRepository.findAllByIdShopId(shopId).stream()
            .collect(Collectors.toMap(
                e -> e.getId().getVariantId(),
                e -> new SaleStock(shopId, e.getId().getVariantId(), e.getQuantityOnHand(), e.getQuantityReserved(), e.getVersion())
            ));

        return variants.stream()
            .map(v -> new InventoryRow(
                v.productId(),
                v.productSku(),
                v.productTitle(),
                v.supportsRental(),
                v.supportsSale(),
                v.variantId(),
                v.variantSku(),
                v.sizeLabel(),
                v.colorLabel(),
                v.rentalBasePrice(),
                v.rentalBaseDays(),
                v.rentalExtraDayPrice(),
                v.securityDepositAmount(),
                v.salePrice(),
                rentalByVariant.getOrDefault(v.variantId(), new RentalStock(shopId, v.variantId(), 0, 0, 0L)),
                saleByVariant.getOrDefault(v.variantId(), new SaleStock(shopId, v.variantId(), 0, 0, 0L))
            ))
            .toList();
    }

    @Transactional
    public RentalStock adjustRentalStock(
        UUID shopId,
        UUID variantId,
        UUID actorUserId,
        int totalDelta,
        int maintenanceDelta,
        String reason
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (totalDelta == 0 && maintenanceDelta == 0) {
            throw new BusinessRuleException("ZERO_STOCK_ADJUSTMENT", "Vui lòng nhập số lượng điều chỉnh khác 0");
        }

        if (!catalogQueryApi.variantExistsInShop(shopId, variantId)) {
            throw new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể trong cửa hàng");
        }

        rentalStockRepository.ensureRowExists(shopId, variantId);
        RentalStockEntity entity = rentalStockRepository.findForUpdate(shopId, variantId)
            .orElseThrow(() -> new IllegalStateException("Rental stock row missing after ensureRowExists"));

        try {
            entity.adjust(totalDelta, maintenanceDelta);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_RENTAL_STOCK_ADJUSTMENT", ex.getMessage());
        }

        RentalStockEntity saved = rentalStockRepository.save(entity);

        String movementType = totalDelta != 0 ? "RENTAL_STOCK_ADJUST" : "RENTAL_MAINTENANCE_ADJUST";
        int recordedDelta = totalDelta != 0 ? totalDelta : maintenanceDelta;
        movementRepository.save(new InventoryMovementEntity(
            shopId,
            variantId,
            movementType,
            recordedDelta,
            reason,
            actorUserId,
            Instant.now(clock)
        ));

        return new RentalStock(
            shopId,
            variantId,
            saved.getQuantityTotal(),
            saved.getQuantityMaintenance(),
            saved.getVersion()
        );
    }

    @Transactional
    public SaleStock adjustSaleStock(
        UUID shopId,
        UUID variantId,
        UUID actorUserId,
        int quantityDelta,
        String reason
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (quantityDelta == 0) {
            throw new BusinessRuleException("ZERO_STOCK_ADJUSTMENT", "Vui lòng nhập số lượng điều chỉnh khác 0");
        }

        if (!catalogQueryApi.variantExistsInShop(shopId, variantId)) {
            throw new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể trong cửa hàng");
        }

        saleStockRepository.ensureRowExists(shopId, variantId);
        SaleStockEntity entity = saleStockRepository.findForUpdate(shopId, variantId)
            .orElseThrow(() -> new IllegalStateException("Sale stock row missing after ensureRowExists"));

        int newOnHand = entity.getQuantityOnHand() + quantityDelta;
        if (newOnHand < 0) {
            throw new BusinessRuleException("NEGATIVE_SALE_STOCK", "Tồn kho bán không được nhỏ hơn 0");
        }
        if (newOnHand < entity.getQuantityReserved()) {
            throw new BusinessRuleException(
                "SALE_STOCK_BELOW_RESERVED",
                "Tồn kho bán (" + newOnHand + ") không được nhỏ hơn số lượng đang giữ chỗ (" + entity.getQuantityReserved() + ")"
            );
        }

        entity.adjustStock(quantityDelta);
        SaleStockEntity saved = saleStockRepository.save(entity);

        movementRepository.save(new InventoryMovementEntity(
            shopId,
            variantId,
            "SALE_STOCK_ADJUST",
            quantityDelta,
            reason,
            actorUserId,
            Instant.now(clock)
        ));

        return new SaleStock(
            shopId,
            variantId,
            saved.getQuantityOnHand(),
            saved.getQuantityReserved(),
            saved.getVersion()
        );
    }

    @Transactional(readOnly = true)
    public List<InventoryMovement> listMovements(UUID shopId, UUID actorUserId, UUID variantId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);

        List<InventoryMovementEntity> entities = variantId != null
            ? movementRepository.findTop100ByShopIdAndVariantIdOrderByRecordedAtDesc(shopId, variantId)
            : movementRepository.findTop100ByShopIdOrderByRecordedAtDesc(shopId);

        return entities.stream()
            .map(e -> new InventoryMovement(
                e.getId(),
                e.getShopId(),
                e.getVariantId(),
                e.getMovementType(),
                e.getQuantityDelta(),
                e.getReason(),
                e.getActorUserId(),
                e.getRecordedAt()
            ))
            .toList();
    }
}
