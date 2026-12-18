package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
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
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class InventoryService {

    public record ProductSaleAvailability(
        UUID productId,
        List<VariantSaleAvailability> variants
    ) {}

    public record VariantSaleAvailability(
        UUID variantId,
        int availableQuantity,
        boolean inStock
    ) {}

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
    private final ShopDirectory shopDirectory;
    private final CatalogQueryApi catalogQueryApi;
    private final SpringDataRentalStockRepository rentalStockRepository;
    private final SpringDataSaleStockRepository saleStockRepository;
    private final SpringDataInventoryMovementRepository movementRepository;
    private final RentalBookingOverlapPort overlapPort;
    private final RentalUnitService rentalUnitService;
    private final Clock clock;

    public InventoryService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        CatalogQueryApi catalogQueryApi,
        SpringDataRentalStockRepository rentalStockRepository,
        SpringDataSaleStockRepository saleStockRepository,
        SpringDataInventoryMovementRepository movementRepository,
        RentalBookingOverlapPort overlapPort,
        RentalUnitService rentalUnitService,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockRepository = rentalStockRepository;
        this.saleStockRepository = saleStockRepository;
        this.movementRepository = movementRepository;
        this.overlapPort = overlapPort;
        this.rentalUnitService = rentalUnitService;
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

        int newTotal = entity.getQuantityTotal() + totalDelta;
        int newMaint = entity.getQuantityMaintenance() + maintenanceDelta;
        int newUsable = newTotal - newMaint;
        if (totalDelta < 0 || maintenanceDelta > 0) {
            Instant now = Instant.now(clock);
            Instant windowEnd = now.plus(365, ChronoUnit.DAYS);
            int bufferHours = shopDirectory.findOperationalInfoByShopId(shopId)
                .map(ShopDirectory.ShopOperationalInfo::postReturnBufferHours)
                .orElse(24);
            int peakBooked = RentalAvailabilityService.computePeakConcurrency(
                overlapPort.findActiveOverlappingBookings(
                    shopId,
                    variantId,
                    now,
                    windowEnd,
                    bufferHours
                ),
                now,
                windowEnd
            );
            if (newUsable < peakBooked) {
                throw new ConflictException(
                    "RENTAL_STOCK_IN_USE",
                    "Không thể giảm tồn kho khả dụng xuống " + Math.max(0, newUsable)
                        + " vì đã có " + peakBooked + " chiếc được đặt lịch."
                );
            }
        }

        try {
            entity.adjust(totalDelta, maintenanceDelta);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_RENTAL_STOCK_ADJUSTMENT", ex.getMessage());
        }

        RentalStockEntity saved = rentalStockRepository.save(entity);
        rentalUnitService.syncUnitsForStockAdjustment(shopId, variantId, totalDelta, maintenanceDelta);

        Instant now = Instant.now(clock);
        if (totalDelta != 0) {
            movementRepository.save(new InventoryMovementEntity(
                shopId,
                variantId,
                "RENTAL_STOCK_ADJUST",
                totalDelta,
                reason,
                actorUserId,
                now
            ));
        }
        if (maintenanceDelta != 0) {
            movementRepository.save(new InventoryMovementEntity(
                shopId,
                variantId,
                "RENTAL_MAINTENANCE_ADJUST",
                maintenanceDelta,
                reason,
                actorUserId,
                now
            ));
        }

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

    @Transactional(readOnly = true)
    public ProductSaleAvailability getStorefrontSaleAvailability(String shopSlug, UUID productId) {
        ShopDirectory.PublicShopInfo shop = shopDirectory.findActiveStorefrontBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        List<CatalogQueryApi.VariantCatalogInfo> variants = catalogQueryApi.findPublishedVariantsByProduct(shop.id(), productId);
        if (variants.isEmpty()) {
            throw new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm hoặc sản phẩm chưa có biến thể");
        }

        Map<UUID, SaleStockEntity> saleByVariant = saleStockRepository.findAllByIdShopId(shop.id()).stream()
            .collect(Collectors.toMap(s -> s.getId().getVariantId(), s -> s));

        List<VariantSaleAvailability> result = variants.stream()
            .map(v -> {
                SaleStockEntity s = saleByVariant.get(v.variantId());
                int available = s != null ? Math.max(0, s.getQuantityOnHand() - s.getQuantityReserved()) : 0;
                return new VariantSaleAvailability(v.variantId(), available, available > 0);
            })
            .toList();

        return new ProductSaleAvailability(productId, result);
    }
}
