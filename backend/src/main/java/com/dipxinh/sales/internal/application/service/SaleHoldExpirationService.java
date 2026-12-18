package com.dipxinh.sales.internal.application.service;

import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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

    private static final Logger log = LoggerFactory.getLogger(SaleHoldExpirationService.class);

    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SaleStockApi saleStockApi;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public SaleHoldExpirationService(
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SaleStockApi saleStockApi,
        TransactionTemplate transactionTemplate,
        Clock clock
    ) {
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.saleStockApi = saleStockApi;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000L)
    public void releaseExpiredHolds() {
        List<UUID> expiredIds = orderRepo.findExpiredHoldOrderIds(Instant.now(clock));
        for (UUID orderId : expiredIds) {
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    SaleOrderEntity order = orderRepo.findForUpdateById(orderId).orElse(null);
                    if (order != null) {
                        expireLockedOrderInCurrentTx(order, Instant.now(clock));
                    }
                });
            } catch (Exception ex) {
                log.warn("Failed to expire stale sale order id={}: {}", orderId, ex.getMessage());
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void expireExpiredForShopInCurrentTx(UUID shopId, Instant now) {
        List<SaleOrderEntity> expiredOrders = orderRepo.findExpiredHoldsForUpdateByShopId(shopId, now);
        for (SaleOrderEntity order : expiredOrders) {
            expireLockedOrderInCurrentTx(order, now);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean expireLockedOrderInCurrentTx(SaleOrderEntity order, Instant now) {
        if (order == null
            || order.getStatus() != SaleOrderStatus.PENDING_PAYMENT
            || order.getTransferReportedAt() != null
            || order.getHoldExpiresAt() == null
            || now.isBefore(order.getHoldExpiresAt())) {
            return false;
        }

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();

        for (SaleOrderItemEntity item : items) {
            saleStockApi.releaseReservation(order.getShopId(), item.getVariantId(), item.getQuantity());
        }

        order.markExpired();
        orderRepo.save(order);
        return true;
    }
}
