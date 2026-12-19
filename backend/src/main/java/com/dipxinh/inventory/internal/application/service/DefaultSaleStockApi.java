package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.inventory.internal.infrastructure.entity.InventoryMovementEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.SaleStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.SaleStockId;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataInventoryMovementRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataSaleStockRepository;
import com.dipxinh.shared.exception.ConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
public class DefaultSaleStockApi implements SaleStockApi {

    private final SpringDataSaleStockRepository saleStockRepo;
    private final SpringDataInventoryMovementRepository movementRepo;
    private final Clock clock;

    public DefaultSaleStockApi(
        SpringDataSaleStockRepository saleStockRepo,
        SpringDataInventoryMovementRepository movementRepo,
        Clock clock
    ) {
        this.saleStockRepo = saleStockRepo;
        this.movementRepo = movementRepo;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public int getAvailableQuantity(UUID shopId, UUID variantId) {
        return saleStockRepo.findById(new SaleStockId(shopId, variantId))
            .map(s -> Math.max(0, s.getQuantityOnHand() - s.getQuantityReserved()))
            .orElse(0);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserveStock(UUID shopId, UUID variantId, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        SaleStockEntity entity = lockSaleStock(shopId, variantId);
        int available = entity.getQuantityOnHand() - entity.getQuantityReserved();
        if (available < quantity) {
            throw new ConflictException(
                "INSUFFICIENT_SALE_STOCK",
                "Sản phẩm chỉ còn " + Math.max(0, available) + " sản phẩm có sẵn để bán"
            );
        }
        entity.reserve(quantity);
        saleStockRepo.save(entity);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseReservation(UUID shopId, UUID variantId, int quantity) {
        if (quantity <= 0) {
            return;
        }
        SaleStockEntity entity = lockSaleStock(shopId, variantId);
        entity.release(quantity);
        saleStockRepo.save(entity);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void commitSaleOut(
        UUID shopId,
        UUID variantId,
        int quantity,
        boolean releaseReserved,
        String orderPublicCode,
        UUID actorUserId
    ) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        SaleStockEntity entity = lockSaleStock(shopId, variantId);
        if (releaseReserved) {
            if (entity.getQuantityReserved() < quantity) {
                throw new ConflictException(
                    "RESERVATION_EXPIRED_OR_MISMATCH",
                    "Giữ chỗ tồn kho cho đơn " + orderPublicCode + " không đủ hoặc đã hết hạn."
                );
            }
            if (entity.getQuantityOnHand() < quantity) {
                throw new ConflictException("INSUFFICIENT_SALE_STOCK", "Tồn kho bán không đủ để xuất đơn " + orderPublicCode);
            }
            entity.release(quantity);
            entity.adjustStock(-quantity);
        } else {
            int available = entity.getQuantityOnHand() - entity.getQuantityReserved();
            if (available < quantity) {
                throw new ConflictException(
                    "INSUFFICIENT_SALE_STOCK",
                    "Sản phẩm chỉ còn " + Math.max(0, available) + " sản phẩm khả dụng"
                );
            }
            entity.adjustStock(-quantity);
        }
        saleStockRepo.save(entity);
        movementRepo.save(new InventoryMovementEntity(
            shopId,
            variantId,
            "SALE_OUT",
            -quantity,
            "Xuất bán đơn " + orderPublicCode,
            actorUserId,
            Instant.now(clock)
        ));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void restockCancelledSale(
        UUID shopId,
        UUID variantId,
        int quantity,
        String orderPublicCode,
        String reason,
        UUID actorUserId
    ) {
        if (quantity <= 0) {
            return;
        }
        SaleStockEntity entity = lockSaleStock(shopId, variantId);
        entity.adjustStock(quantity);
        saleStockRepo.save(entity);
        String movementReason = reason != null && !reason.isBlank()
            ? "Hoàn kho hủy đơn " + orderPublicCode + ": " + reason.trim()
            : "Hoàn kho hủy đơn " + orderPublicCode;
        movementRepo.save(new InventoryMovementEntity(
            shopId,
            variantId,
            "SALE_CANCEL_RESTOCK",
            quantity,
            movementReason,
            actorUserId,
            Instant.now(clock)
        ));
    }

    private SaleStockEntity lockSaleStock(UUID shopId, UUID variantId) {
        saleStockRepo.ensureRowExists(shopId, variantId);
        return saleStockRepo.findForUpdate(shopId, variantId)
            .orElseThrow(() -> new IllegalStateException("Sale stock row missing after ensureRowExists"));
    }
}
