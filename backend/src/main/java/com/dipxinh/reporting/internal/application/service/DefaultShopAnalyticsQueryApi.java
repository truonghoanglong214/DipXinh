package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.reporting.api.ShopAnalyticsQueryApi;
import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

@Service
public class DefaultShopAnalyticsQueryApi implements ShopAnalyticsQueryApi {

    private final ShopReportingService shopReportingService;

    public DefaultShopAnalyticsQueryApi(ShopReportingService shopReportingService) {
        this.shopReportingService = shopReportingService;
    }

    @Override
    public ShopAnalyticsSnapshot getShopAnalytics(UUID shopId, LocalDate fromDate, LocalDate toDate) {
        ShopAnalyticsResponse r = shopReportingService.getAnalyticsInternal(shopId, fromDate, toDate);
        int overdueCount = (int) r.depositRiskOrders().stream()
            .filter(ShopAnalyticsResponse.DepositRiskOrderItem::isOverdue)
            .count();
        return new ShopAnalyticsSnapshot(
            r.fromDate(),
            r.toDate(),
            r.kpis().totalRevenue(),
            r.kpis().totalRevenueDeltaPercent(),
            r.kpis().rentalRevenue(),
            r.kpis().rentalRevenueDeltaPercent(),
            r.kpis().saleRevenue(),
            r.kpis().saleRevenueDeltaPercent(),
            r.kpis().cashIn(),
            r.kpis().cashOut(),
            r.kpis().netCashflow(),
            r.kpis().heldDeposits(),
            r.kpis().heldDepositOrdersCount(),
            r.kpis().depositsDueNext7Days(),
            r.kpis().pendingReceivables(),
            r.kpis().totalOrdersCount(),
            r.kpis().averageOrderValue(),
            r.bySource().lateFee(),
            r.bySource().damageFee(),
            overdueCount,
            r.depositRiskOrders().size(),
            r.byChannel().stream()
                .map(c -> new ChannelMetric(c.channel(), c.revenue(), c.ordersCount()))
                .toList(),
            r.byPaymentMethod().stream()
                .map(m -> new MethodMetric(m.method(), m.cashIn(), m.cashOut(), m.netAmount(), m.txCount()))
                .toList(),
            r.topProducts().stream()
                .map(p -> new TopProductMetric(p.productTitle(), p.category(), p.revenue(), p.quantity(), p.ordersCount()))
                .toList()
        );
    }
}
