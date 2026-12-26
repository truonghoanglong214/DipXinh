package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.domain.OrderChannel;
import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.finance.api.RentalFinanceApi;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import com.dipxinh.inventory.internal.application.service.RentalAvailabilityService;
import com.dipxinh.inventory.internal.application.service.RentalUnitService;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockId;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalStockRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitAssignmentRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitRepository;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OverbookingAndNoShowTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void detectsAndNotifiesOverbookingRiskWhenUsableQtyDropsBelowConfirmedBooking() {
        UUID shopId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();

        ShopDirectory shopDir = mock(ShopDirectory.class);
        SpringDataRentalStockRepository stockRepo = mock(SpringDataRentalStockRepository.class);
        RentalBookingOverlapPort overlapPort = mock(RentalBookingOverlapPort.class);
        ShopNotificationApi notifApi = mock(ShopNotificationApi.class);

        RentalStockEntity stock = mock(RentalStockEntity.class);
        when(stock.getQuantityTotal()).thenReturn(1);
        when(stock.getQuantityMaintenance()).thenReturn(1); // degraded -> usable = 0
        when(stockRepo.findById(new RentalStockId(shopId, variantId))).thenReturn(Optional.of(stock));

        Instant tomorrow = NOW.plus(1, ChronoUnit.DAYS);
        Instant dayAfter = NOW.plus(2, ChronoUnit.DAYS);
        when(overlapPort.findUpcomingConfirmedBookings(eq(shopId), eq(variantId), any(), any(), eq(24)))
            .thenReturn(List.of(new RentalBookingOverlapPort.ConfirmedBookingSlot(
                UUID.randomUUID(), "DXR-TOMORROW", tomorrow, dayAfter, 1
            )));
        when(overlapPort.findActiveOverlappingBookings(eq(shopId), eq(variantId), any(), any(), eq(24)))
            .thenReturn(List.of(new RentalBookingOverlapPort.BookedInterval(tomorrow, dayAfter, 1)));
        when(shopDir.findOperationalInfoByShopId(shopId)).thenReturn(Optional.of(
            new ShopDirectory.ShopOperationalInfo(
                shopId, "aurora", "Aurora", true, 24, 60,
                BigDecimal.ZERO, BigDecimal.ZERO, "{}", "09:00-21:00", "Asia/Ho_Chi_Minh",
                "{}", true, null, 500
            )
        ));

        RentalAvailabilityService svc = new RentalAvailabilityService(
            shopDir, mock(CatalogQueryApi.class), stockRepo,
            mock(SpringDataRentalUnitRepository.class),
            mock(SpringDataRentalUnitAssignmentRepository.class),
            mock(RentalUnitService.class),
            overlapPort, notifApi, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        List<String> conflicts = svc.detectAndNotifyOverbookingRisk(shopId, variantId, NOW, 24);

        assertEquals(List.of("DXR-TOMORROW"), conflicts);
        verify(notifApi).notifyShopStaff(eq(shopId), eq("RENTAL_OVERBOOKING_RISK"), eq(variantId), any());
    }

    @Test
    void markNoShowRejectsOrderBeforePickupTime() {
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();

        TenantGuard guard = mock(TenantGuard.class);
        RentalOrderSupport support = mock(RentalOrderSupport.class);
        when(guard.requireRoleAllowingSuspendedSettlement(shopId, managerId, ShopRoleCode.MANAGER))
            .thenReturn(ShopRoleCode.MANAGER);

        RentalOrderEntity order = new RentalOrderEntity(
            shopId, UUID.randomUUID(), "DXR-EARLY1", OrderChannel.STOREFRONT,
            NOW.plusSeconds(900), NOW.plus(2, ChronoUnit.HOURS), NOW.plus(2, ChronoUnit.DAYS),
            NOW.plus(3, ChronoUnit.DAYS), "IN_STORE", "IN_STORE", null, BigDecimal.ZERO,
            null, "[]", new BigDecimal("500000"), new BigDecimal("150000"), new BigDecimal("1000000"), NOW
        );
        order.confirmAdvance(new BigDecimal("150000"), NOW);
        when(support.lockOrderForShop(shopId, orderId)).thenReturn(order);

        RentalOrderLifecycleService service = new RentalOrderLifecycleService(
            mock(ShopDirectory.class), guard, mock(CatalogQueryApi.class), mock(RentalStockApi.class),
            mock(RentalFinanceApi.class), mock(ShopNotificationApi.class),
            mock(SpringDataRentalOrderRepository.class),
            mock(SpringDataRentalOrderItemRepository.class),
            support, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        BusinessRuleException ex = assertThrows(BusinessRuleException.class, () ->
            service.markNoShow(shopId, orderId, managerId, "Test")
        );
        assertEquals("PICKUP_TIME_NOT_REACHED", ex.getCode());
        assertEquals(RentalOrderStatus.CONFIRMED, order.getStatus());
    }

    @Test
    void swapVariantRejectsDifferentPricingForStaff() {
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID oldVarId = UUID.randomUUID();
        UUID newVarId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();

        TenantGuard guard = mock(TenantGuard.class);
        CatalogQueryApi catalog = mock(CatalogQueryApi.class);
        RentalOrderSupport support = mock(RentalOrderSupport.class);
        SpringDataRentalOrderItemRepository itemRepo = mock(SpringDataRentalOrderItemRepository.class);

        when(guard.requireRole(shopId, staffId, ShopRoleCode.STAFF)).thenReturn(ShopRoleCode.STAFF);
        when(support.loadShopOperationalInfo(shopId)).thenReturn(new ShopDirectory.ShopOperationalInfo(
            shopId, "aurora", "Aurora", true, 24, 60,
            BigDecimal.ZERO, BigDecimal.ZERO, "{}", "09:00-21:00", "Asia/Ho_Chi_Minh",
            "{}", true, null, 500
        ));

        RentalOrderEntity order = new RentalOrderEntity(
            shopId, UUID.randomUUID(), "DXR-SWAP1", OrderChannel.STOREFRONT,
            NOW.plusSeconds(900), NOW.plus(1, ChronoUnit.DAYS), NOW.plus(3, ChronoUnit.DAYS),
            NOW.plus(4, ChronoUnit.DAYS), "IN_STORE", "IN_STORE", null, BigDecimal.ZERO,
            null, "[]", new BigDecimal("500000"), new BigDecimal("150000"), new BigDecimal("1000000"), NOW
        );
        order.confirmAdvance(new BigDecimal("150000"), NOW);
        when(support.lockOrderForShop(shopId, orderId)).thenReturn(order);

        var item = new com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity(
            shopId, orderId, oldVarId, productId, "Váy dạ hội", "VDH-M", "M", "Đỏ", 1,
            new BigDecimal("500000"), new BigDecimal("500000"), 3, new BigDecimal("100000"),
            new BigDecimal("1000000"), new BigDecimal("500000"), new BigDecimal("1000000")
        );
        org.springframework.test.util.ReflectionTestUtils.setField(item, "id", orderItemId);
        when(itemRepo.findAllByShopIdAndOrderId(shopId, orderId)).thenReturn(List.of(item));

        when(catalog.findVariant(shopId, oldVarId)).thenReturn(Optional.of(new CatalogQueryApi.VariantCatalogInfo(
            oldVarId, productId, "VDH", "Váy dạ hội", true, false, true, "[]", "VDH-M", "M", "Đỏ",
            new BigDecimal("500000"), 3, new BigDecimal("100000"), new BigDecimal("1000000"), null, null
        )));
        when(catalog.findVariant(shopId, newVarId)).thenReturn(Optional.of(new CatalogQueryApi.VariantCatalogInfo(
            newVarId, productId, "VDH", "Váy dạ hội", true, false, true, "[]", "VDH-L", "L", "Vàng",
            new BigDecimal("650000"), 3, new BigDecimal("100000"), new BigDecimal("1000000"), null, null
        )));

        RentalOrderLifecycleService service = new RentalOrderLifecycleService(
            mock(ShopDirectory.class), guard, catalog, mock(RentalStockApi.class),
            mock(RentalFinanceApi.class), mock(ShopNotificationApi.class),
            mock(SpringDataRentalOrderRepository.class), itemRepo,
            support, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        BusinessRuleException ex = assertThrows(BusinessRuleException.class, () ->
            service.swapVariant(shopId, orderId, staffId,
                new com.dipxinh.booking.internal.web.dto.SwapRentalVariantRequest(orderItemId, newVarId, "Đổi size"))
        );
        assertEquals("PRICE_MISMATCH_MANAGER_CANCEL_REQUIRED", ex.getCode());
    }
}
