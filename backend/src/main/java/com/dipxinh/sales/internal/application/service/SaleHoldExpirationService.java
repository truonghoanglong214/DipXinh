package com.dipxinh.sales.internal.application.service;

import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Releases expired 30-minute Storefront sale holds where the buyer has not reported transfer.
 */
@Service
public class SaleHoldExpirationService {

    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SaleStockApi saleStockApi;
    private final Clock clock;

    public SaleHoldExpirationService(
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SaleStockApi saleStockApi,
        Clock clock
    ) {
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.saleStockApi = saleStockApi;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000L)
    public void releaseExpiredHolds() {
        List<UUID> expiredIds = orderRepo.findExpiredHoldOrderIds(Instant.now(clock));
        for (UUID orderId : expiredIds) {
            expireSingleOrder(orderId);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expireSingleOrder(UUID orderId) {
        SaleOrderEntity order = orderRepo.findForUpdateById(orderId).orElse(null);
        if (order == null
            || order.getStatus() != SaleOrderStatus.PENDING_PAYMENT
            || order.getTransferReportedAt() != null
            || order.getHoldExpiresAt() == null
            || Instant.now(clock).isBefore(order.getHoldExpiresAt())) {
            return;
        }

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();

        for (SaleOrderItemEntity item : items) {
            saleStockApi.releaseReservation(order.getShopId(), item.getVariantId(), item.getQuantity());
        }

        order.markExpired();
        orderRepo.save(order);
    }
}
