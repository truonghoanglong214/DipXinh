package com.dipxinh.sales;

import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.sales.internal.application.service.SaleHoldExpirationService;
import com.dipxinh.sales.internal.domain.SaleChannel;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.shared.util.ClientIpResolver;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SaleHoldTtlAndCodProtectionTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void expiresTransferReportedOrderOnceVerificationTtlPasses() {
        SpringDataSaleOrderRepository orderRepo = mock(SpringDataSaleOrderRepository.class);
        SpringDataSaleOrderItemRepository itemRepo = mock(SpringDataSaleOrderItemRepository.class);
        SaleStockApi saleStockApi = mock(SaleStockApi.class);
        UUID shopId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();

        SaleOrderEntity order = new SaleOrderEntity(
            shopId, UUID.randomUUID(), "DXS-TEST01", SaleChannel.STOREFRONT, SaleOrderStatus.PENDING_PAYMENT,
            "IN_STORE", null, null, new BigDecimal("500000"), BigDecimal.ZERO, new BigDecimal("500000"),
            "BANK_TRANSFER", NOW.plusSeconds(1800), null, NOW.minusSeconds(3600)
        );
        order.reportTransfer("FT999", NOW.minusSeconds(600), NOW.minusSeconds(1));

        when(itemRepo.findAllByShopIdAndOrderId(eq(shopId), any())).thenReturn(List.of(
            new SaleOrderItemEntity(shopId, UUID.randomUUID(), variantId, UUID.randomUUID(), "Váy", "SKU1", "M", "Đỏ", 2, new BigDecimal("250000"), new BigDecimal("500000"))
        ));

        SaleHoldExpirationService service = new SaleHoldExpirationService(
            orderRepo, itemRepo, saleStockApi, mock(TransactionTemplate.class), Clock.fixed(NOW, ZoneOffset.UTC)
        );

        boolean expired = service.expireLockedOrderInCurrentTx(order, NOW);

        assertTrue(expired, "Transfer-reported order past verification TTL must expire");
        assertEquals(SaleOrderStatus.EXPIRED, order.getStatus());
        verify(saleStockApi).releaseReservation(shopId, variantId, 2);
    }

    @Test
    void confirmCodClearsHoldExpirationAndPreventsAutoExpiry() {
        UUID actorId = UUID.randomUUID();
        SaleOrderEntity codOrder = new SaleOrderEntity(
            UUID.randomUUID(), UUID.randomUUID(), "DXS-COD01", SaleChannel.STOREFRONT, SaleOrderStatus.PENDING_PAYMENT,
            "LOCAL_DELIVERY", "123 Lê Lợi", null, new BigDecimal("300000"), new BigDecimal("30000"), new BigDecimal("330000"),
            "COD", NOW.plusSeconds(86400), null, NOW
        );

        codOrder.confirmCod(actorId, NOW.plusSeconds(300));

        assertEquals(NOW.plusSeconds(300), codOrder.getCodConfirmedAt());
        assertEquals(actorId, codOrder.getCodConfirmedBy());
        assertNull(codOrder.getHoldExpiresAt(), "Confirmed COD order must clear hold expiration");
    }

    @Test
    void resolvesFirstForwardedIpCleanly() {
        assertEquals("203.0.113.10", ClientIpResolver.resolve("203.0.113.10, 10.0.0.1", "127.0.0.1"));
        assertEquals("127.0.0.1", ClientIpResolver.resolve("   ", "127.0.0.1"));
    }
}
