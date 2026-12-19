package com.dipxinh.support.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.api.ShopAnalyticsQueryApi;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.ServiceUnavailableException;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsRequest;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsResult;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class ShopAiInsightsService {

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final ShopAnalyticsQueryApi analyticsQueryApi;
    private final AiServicePort aiServicePort;

    public ShopAiInsightsService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        ShopAnalyticsQueryApi analyticsQueryApi,
        AiServicePort aiServicePort
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.analyticsQueryApi = analyticsQueryApi;
        this.aiServicePort = aiServicePort;
    }

    @Transactional(readOnly = true)
    public ShopInsightsResult generateInsights(UUID shopId, UUID actorUserId, LocalDate fromDate, LocalDate toDate) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        if (!aiServicePort.isEnabled()) {
            throw new ServiceUnavailableException("AI_SERVICE_UNAVAILABLE", "Trợ lý AI hiện chưa được bật. Vui lòng thử lại sau.");
        }

        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        ShopAnalyticsQueryApi.ShopAnalyticsSnapshot snap = analyticsQueryApi.getShopAnalytics(shopId, fromDate, toDate);
        Map<String, Object> analyticsMap = new LinkedHashMap<>();
        analyticsMap.put("totalRevenue", snap.totalRevenue());
        analyticsMap.put("totalRevenueDeltaPercent", snap.totalRevenueDeltaPercent());
        analyticsMap.put("rentalRevenue", snap.rentalRevenue());
        analyticsMap.put("saleRevenue", snap.saleRevenue());
        analyticsMap.put("cashIn", snap.cashIn());
        analyticsMap.put("cashOut", snap.cashOut());
        analyticsMap.put("netCashflow", snap.netCashflow());
        analyticsMap.put("heldDeposits", snap.heldDeposits());
        analyticsMap.put("heldDepositOrdersCount", snap.heldDepositOrdersCount());
        analyticsMap.put("depositsDueNext7Days", snap.depositsDueNext7Days());
        analyticsMap.put("pendingReceivables", snap.pendingReceivables());
        analyticsMap.put("totalOrdersCount", snap.totalOrdersCount());
        analyticsMap.put("averageOrderValue", snap.averageOrderValue());
        analyticsMap.put("lateFeeRevenue", snap.lateFeeRevenue());
        analyticsMap.put("damageFeeRevenue", snap.damageFeeRevenue());
        analyticsMap.put("overdueDepositOrdersCount", snap.overdueDepositOrdersCount());
        analyticsMap.put("dueDepositOrdersCount", snap.dueDepositOrdersCount());
        analyticsMap.put("byChannel", snap.byChannel());
        analyticsMap.put("byPaymentMethod", snap.byPaymentMethod());
        analyticsMap.put("topProducts", snap.topProducts());

        try {
            return aiServicePort.generateShopInsights(new ShopInsightsRequest(
                shop.name(),
                snap.fromDate(),
                snap.toDate(),
                analyticsMap
            ));
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServiceUnavailableException("AI_SERVICE_UNAVAILABLE", "Không thể kết nối dịch vụ AI lúc này. Số liệu báo cáo vẫn hoạt động bình thường.");
        }
    }
}
