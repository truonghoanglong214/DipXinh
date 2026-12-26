package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopPlanQuotaExceededEvent;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PlatformShopPlanDowngradeWarningTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void publishesQuotaExceededEventAndReturnsWarningsOnDowngrade() {
        UUID shopId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();

        TenantGuard guard = mock(TenantGuard.class);
        ShopRepository shopRepo = mock(ShopRepository.class);
        AppUserRepository userRepo = mock(AppUserRepository.class);
        ShopProvisioningPort provPort = mock(ShopProvisioningPort.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        Shop shop = new Shop(shopId, "aurora", "Aurora", ShopStatus.ACTIVE, ownerId, NOW);
        when(shopRepo.findById(shopId)).thenReturn(Optional.of(shop));
        when(userRepo.findById(ownerId)).thenReturn(Optional.empty());
        when(provPort.findActivePlanByCode("STARTER")).thenReturn(Optional.of(
            new ShopProvisioningPort.SaasPlanInfo(planId, "STARTER", "Starter", 2, 10, new BigDecimal("199000"), true)
        ));
        when(provPort.findShopQuota(shopId)).thenReturn(Optional.of(
            new ShopProvisioningPort.ShopQuotaInfo("STARTER", "Starter", "ACTIVE", NOW, NOW.plusSeconds(86400), 2, 10, 4, 25)
        ));

        PlatformShopService service = new PlatformShopService(
            guard, shopRepo, userRepo, provPort, publisher, Clock.fixed(NOW, ZoneOffset.UTC)
        );

        var summary = service.updateShopPlan(shopId, adminId, "STARTER", "Downgrade test");

        assertEquals(2, summary.quotaWarnings().size());
        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(eventCaptor.capture());
        assertInstanceOf(ShopPlanQuotaExceededEvent.class, eventCaptor.getValue());
        ShopPlanQuotaExceededEvent evt = (ShopPlanQuotaExceededEvent) eventCaptor.getValue();
        assertEquals(shopId, evt.shopId());
        assertEquals("STARTER", evt.planCode());
        assertEquals(2, evt.warnings().size());
    }
}
