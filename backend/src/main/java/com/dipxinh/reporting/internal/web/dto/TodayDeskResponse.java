package com.dipxinh.reporting.internal.web.dto;

import java.util.List;
import java.util.UUID;

public record TodayDeskResponse(
    UUID shopId,
    String timeZone,
    long pendingRentalOrders,
    long pendingSaleOrders,
    List<ShopReportSummaryResponse.TodayRentalTask> todayPickups,
    List<ShopReportSummaryResponse.TodayRentalTask> todayReturns,
    List<ShopReportSummaryResponse.TodayFittingTask> todayFittings
) {
}
