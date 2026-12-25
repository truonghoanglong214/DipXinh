package com.dipxinh.reporting.internal.application.port.out;

import com.dipxinh.reporting.internal.web.dto.ShopAnalyticsResponse;
import com.dipxinh.reporting.internal.web.dto.ShopReportSummaryResponse;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ShopReportingQueryPort {

    record RentalStats(
        BigDecimal rentalRevenue,
        BigDecimal rentalCollected,
        BigDecimal lateFeeRevenue,
        BigDecimal damageFeeRevenue,
        long ordersCount
    ) {}

    record SaleStats(BigDecimal saleRevenue, long ordersCount) {}

    record CashflowTotals(BigDecimal cashIn, BigDecimal cashOut) {
        public BigDecimal netCashflow() {
            return cashIn.subtract(cashOut).setScale(2, RoundingMode.HALF_UP);
        }
    }

    record HeldDepositSummary(BigDecimal heldDeposits, long heldOrdersCount, BigDecimal dueNext7Days) {}

    RentalStats queryRentalStats(UUID shopId, Instant start, Instant end);

    SaleStats querySaleStats(UUID shopId, Instant start, Instant end);

    BigDecimal queryHeldDeposits(UUID shopId);

    long countPendingRentals(UUID shopId, Instant now);

    long countPendingSales(UUID shopId, Instant now);

    List<ShopReportSummaryResponse.TodayRentalTask> queryTodayPickups(UUID shopId, Instant start, Instant end, Instant now);

    List<ShopReportSummaryResponse.TodayRentalTask> queryTodayReturns(UUID shopId, Instant end);

    List<ShopReportSummaryResponse.TodayFittingTask> queryTodayFittings(UUID shopId, Instant start, Instant end);

    CashflowTotals queryCashflowTotals(UUID shopId, Instant start, Instant end);

    HeldDepositSummary queryHeldDepositSummary(UUID shopId, Instant now, Instant next7Days);

    BigDecimal queryPendingReceivables(UUID shopId, Instant now);

    List<ShopAnalyticsResponse.TimeSeriesPoint> queryShopTimeSeries(
        UUID shopId, LocalDate from, LocalDate to, Instant start, Instant end, String granularity, String tzId
    );

    List<ShopAnalyticsResponse.PaymentMethodBreakdown> queryPaymentMethodBreakdown(UUID shopId, Instant start, Instant end);

    List<ShopAnalyticsResponse.ChannelBreakdown> queryChannelBreakdown(UUID shopId, Instant start, Instant end);

    List<ShopAnalyticsResponse.TopProductItem> queryTopProducts(UUID shopId, Instant start, Instant end);

    List<ShopAnalyticsResponse.DepositRiskOrderItem> queryDepositRiskOrders(UUID shopId, Instant now);
}
