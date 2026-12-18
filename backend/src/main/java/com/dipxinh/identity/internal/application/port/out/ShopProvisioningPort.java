package com.dipxinh.identity.internal.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ShopProvisioningPort {

    record ShopQuotaInfo(
        String planCode,
        String planName,
        String status,
        Instant startsAt,
        Instant endsAt,
        int staffLimit,
        int productLimit,
        long staffUsed,
        long productUsed
    ) {}

    record SaasPlanInfo(
        UUID id,
        String code,
        String name,
        int staffLimit,
        int productLimit,
        BigDecimal pricePerMonth,
        boolean isActive
    ) {}

    void initializeDefaultFittingAndSubscription(UUID shopId, Instant now);

    Optional<ShopQuotaInfo> findShopQuota(UUID shopId);

    List<SaasPlanInfo> listActivePlans();

    List<SaasPlanInfo> listAllPlans();

    Optional<SaasPlanInfo> findPlanById(UUID planId);

    Optional<SaasPlanInfo> findActivePlanByCode(String planCode);

    SaasPlanInfo createPlan(String code, String name, int staffLimit, int productLimit, BigDecimal pricePerMonth, boolean isActive);

    SaasPlanInfo updatePlan(UUID planId, String name, int staffLimit, int productLimit, BigDecimal pricePerMonth, boolean isActive);

    void updateShopPlan(UUID shopId, UUID planId, String planCode, Instant now);

    void extendLatestSubscription(UUID shopId, Instant newEndsAt, String newStatus, Instant now);

    void recordAuditLog(
        UUID shopId,
        UUID actorUserId,
        String action,
        String aggregateType,
        UUID aggregateId,
        Map<String, Object> beforeData,
        Map<String, Object> afterData
    );
}
