package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.sales.internal.domain.SaleChannel;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.PartialSaleRefundRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PartialSaleRefundTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void partialRefundWithoutRestockKeepsOrderCompletedAndTracksRefundedQty() {
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();

        TenantGuard guard = mock(TenantGuard.class);
        SpringDataSaleOrderRepository orderRepo = mock(SpringDataSaleOrderRepository.class);
        SpringDataSaleOrderItemRepository itemRepo = mock(SpringDataSaleOrderItemRepository.class);
        SaleStockApi stockApi = mock(SaleStockApi.class);
        SaleOrderSupport support = mock(SaleOrderSupport.class);

        when(guard.requireRoleAllowingSuspendedSettlement(shopId, managerId, ShopRoleCode.MANAGER))
            .thenReturn(ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = new ShopDirectory.ShopOperationalInfo(
            shopId, "aurora", "Aurora", true, 24, 60,
            BigDecimal.ZERO, BigDecimal.ZERO, "{}", "09:00-21:00", "Asia/Ho_Chi_Minh",
            "{}", true, null, 500
        );
        when(support.loadShopOperationalInfo(shopId)).thenReturn(shop);

        SaleOrderEntity order = new SaleOrderEntity(
            shopId, UUID.randomUUID(), "DXS-PART1", SaleChannel.IN_STORE_POS, SaleOrderStatus.PAID,
            "IN_STORE", null, null, new BigDecimal("900000"), BigDecimal.ZERO, new BigDecimal("900000"),
            "CASH", null, managerId, NOW.minus(1, ChronoUnit.DAYS)
        );
        order.markPaid("CASH", null, managerId, NOW.minus(1, ChronoUnit.DAYS));
        order.markCompleted(managerId, NOW.minus(1, ChronoUnit.DAYS));

        SaleOrderItemEntity item = new SaleOrderItemEntity(
            shopId, orderId, variantId, UUID.randomUUID(), "Áo dài", "SKU-1", "M", "Trắng",
            3, new BigDecimal("300000"), new BigDecimal("900000")
        );
        ReflectionTestUtils.setField(item, "id", itemId);

        when(orderRepo.findForUpdateByShopIdAndId(shopId, orderId)).thenReturn(Optional.of(order));
        when(itemRepo.findAllByShopIdAndOrderId(shopId, orderId)).thenReturn(List.of(item));
        when(orderRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(itemRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(support.loadSingleResponse(any(), eq(shop))).thenReturn(mock(SaleOrderResponse.class));

        SaleOrderLifecycleService service = new SaleOrderLifecycleService(
            mock(ShopDirectory.class), guard, stockApi, mock(CustomerDirectoryApi.class),
            mock(ShopNotificationApi.class), mock(SaleHoldExpirationService.class),
            orderRepo, itemRepo, support, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        service.refundItems(shopId, orderId, managerId, new PartialSaleRefundRequest(
            List.of(new PartialSaleRefundRequest.RefundLine(itemId, 1, false)),
            false, "CASH", "Hàng rách không nhập kho", false
        ));

        assertEquals(SaleOrderStatus.COMPLETED, order.getStatus());
        assertEquals(1, item.getRefundedQuantity());
        assertEquals(new BigDecimal("300000"), order.getRefundedAmount());
        verify(stockApi, never()).restockCancelledSale(any(), any(), anyInt(), any(), any(), any());
    }

    @Test
    void blocksManagerRefundAfterReturnWindowExpires() {
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();

        TenantGuard guard = mock(TenantGuard.class);
        SpringDataSaleOrderRepository orderRepo = mock(SpringDataSaleOrderRepository.class);
        SaleOrderSupport support = mock(SaleOrderSupport.class);

        when(guard.requireRoleAllowingSuspendedSettlement(shopId, managerId, ShopRoleCode.MANAGER))
            .thenReturn(ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = new ShopDirectory.ShopOperationalInfo(
            shopId, "aurora", "Aurora", true, 24, 60,
            BigDecimal.ZERO, BigDecimal.ZERO, "{}", "09:00-21:00", "Asia/Ho_Chi_Minh",
            "{}", true, null, 500
        );
        when(support.loadShopOperationalInfo(shopId)).thenReturn(shop);

        SaleOrderEntity order = new SaleOrderEntity(
            shopId, UUID.randomUUID(), "DXS-OLD1", SaleChannel.IN_STORE_POS, SaleOrderStatus.PAID,
            "IN_STORE", null, null, new BigDecimal("300000"), BigDecimal.ZERO, new BigDecimal("300000"),
            "CASH", null, managerId, NOW.minus(15, ChronoUnit.DAYS)
        );
        order.markPaid("CASH", null, managerId, NOW.minus(15, ChronoUnit.DAYS));
        order.markCompleted(managerId, NOW.minus(10, ChronoUnit.DAYS));
        when(orderRepo.findForUpdateByShopIdAndId(shopId, orderId)).thenReturn(Optional.of(order));

        SaleOrderLifecycleService service = new SaleOrderLifecycleService(
            mock(ShopDirectory.class), guard, mock(SaleStockApi.class), mock(CustomerDirectoryApi.class),
            mock(ShopNotificationApi.class), mock(SaleHoldExpirationService.class),
            orderRepo, mock(SpringDataSaleOrderItemRepository.class), support, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        BusinessRuleException ex = assertThrows(BusinessRuleException.class, () ->
            service.refundItems(shopId, orderId, managerId, new PartialSaleRefundRequest(
                List.of(new PartialSaleRefundRequest.RefundLine(itemId, 1, true)),
                false, "CASH", "Quá hạn", true
            ))
        );
        assertEquals("RETURN_WINDOW_EXPIRED", ex.getCode());
    }
}
