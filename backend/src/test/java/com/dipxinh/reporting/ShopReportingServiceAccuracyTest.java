package com.dipxinh.reporting;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.application.port.out.ShopReportingQueryPort;
import com.dipxinh.reporting.internal.application.service.ShopReportingService;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShopReportingServiceAccuracyTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void returnsZeroAovWhenCancelledSaleLeavesZeroRevenueAndZeroOrders() {
        TenantGuard tenantGuard = mock(TenantGuard.class);
        ShopDirectory shopDirectory = mock(ShopDirectory.class);
        ShopReportingQueryPort queryPort = mock(ShopReportingQueryPort.class);

        UUID shopId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        ShopDirectory.ShopOperationalInfo shop = mock(ShopDirectory.ShopOperationalInfo.class);
        when(shop.timeZone()).thenReturn("Asia/Ho_Chi_Minh");

        when(tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorId, ShopRoleCode.MANAGER))
            .thenReturn(ShopRoleCode.MANAGER);
        when(shopDirectory.findOperationalInfoByShopId(shopId)).thenReturn(Optional.of(shop));

        when(queryPort.queryRentalStats(eq(shopId), any(), any()))
            .thenReturn(new ShopReportingQueryPort.RentalStats(
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0L
            ));
        when(queryPort.querySaleStats(eq(shopId), any(), any()))
            .thenReturn(new ShopReportingQueryPort.SaleStats(BigDecimal.ZERO, 0L));
        when(queryPort.queryCashflowTotals(eq(shopId), any(), any()))
            .thenReturn(new ShopReportingQueryPort.CashflowTotals(BigDecimal.ZERO, BigDecimal.ZERO));
        when(queryPort.queryHeldDepositSummary(eq(shopId), any(), any()))
            .thenReturn(new ShopReportingQueryPort.HeldDepositSummary(BigDecimal.ZERO, 0L, BigDecimal.ZERO));
        when(queryPort.queryPendingReceivables(eq(shopId), any())).thenReturn(BigDecimal.ZERO);
        when(queryPort.queryShopTimeSeries(eq(shopId), any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(queryPort.queryPaymentMethodBreakdown(eq(shopId), any(), any())).thenReturn(List.of());
        when(queryPort.queryChannelBreakdown(eq(shopId), any(), any())).thenReturn(List.of());
        when(queryPort.queryTopProducts(eq(shopId), any(), any())).thenReturn(List.of());
        when(queryPort.queryDepositRiskOrders(eq(shopId), any())).thenReturn(List.of());

        ShopReportingService service = new ShopReportingService(
            tenantGuard, shopDirectory, queryPort, Clock.fixed(NOW, ZoneOffset.UTC)
        );
        ShopAnalyticsResponse resp = service.getAnalytics(
            shopId, actorId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 26), "DAY"
        );

        assertEquals(new BigDecimal("0.00"), resp.kpis().totalRevenue());
        assertEquals(0L, resp.kpis().totalOrdersCount());
        assertEquals(new BigDecimal("0.00"), resp.kpis().averageOrderValue());
    }
}
