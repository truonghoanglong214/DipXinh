package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopPlanQuotaExceededEvent;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopStatus;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PlatformShopService {

    public record PlatformShopSummary(
        UUID id,
        String slug,
        String name,
        ShopStatus status,
        UUID ownerUserId,
        String ownerEmail,
        String ownerDisplayName,
        String planCode,
        String subscriptionStatus,
        Instant subscriptionEndsAt,
        long staffUsed,
        int staffLimit,
        long productUsed,
        int productLimit,
        Instant createdAt,
        List<String> quotaWarnings
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopRepository shopRepository;
    private final AppUserRepository appUserRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public PlatformShopService(
        TenantGuard tenantGuard,
        ShopRepository shopRepository,
        AppUserRepository appUserRepository,
        ShopProvisioningPort shopProvisioningPort,
        ApplicationEventPublisher eventPublisher,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopRepository = shopRepository;
        this.appUserRepository = appUserRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    private static final int MAX_PLATFORM_SHOPS = 500;

    @Transactional(readOnly = true)
    public List<PlatformShopSummary> listAllShops(UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        return shopRepository.findRecent(MAX_PLATFORM_SHOPS).stream()
            .map(this::toSummary)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<ShopProvisioningPort.SaasPlanInfo> listPlans(UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        return shopProvisioningPort.listAllPlans();
    }

    @Transactional(readOnly = true)
    public List<ShopProvisioningPort.SaasPlanInfo> listPublicActivePlans() {
        return shopProvisioningPort.listActivePlans();
    }

    @Transactional
    public ShopProvisioningPort.SaasPlanInfo createPlan(
        UUID actorUserId,
        String code,
        String name,
        int staffLimit,
        int productLimit,
        BigDecimal pricePerMonth,
        boolean isActive
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        String normalizedCode = code.trim().toUpperCase();
        String normalizedName = name.trim();
        var created = shopProvisioningPort.createPlan(
            normalizedCode,
            normalizedName,
            staffLimit,
            productLimit,
            pricePerMonth,
            isActive
        );
        shopProvisioningPort.recordAuditLog(
            null,
            actorUserId,
            "PLATFORM_CREATE_PLAN",
            "SAAS_PLAN",
            created.id(),
            null,
            Map.of(
                "code", created.code(),
                "name", created.name(),
                "staffLimit", created.staffLimit(),
                "productLimit", created.productLimit(),
                "pricePerMonth", created.pricePerMonth()
            )
        );
        return created;
    }

    @Transactional
    public ShopProvisioningPort.SaasPlanInfo updatePlan(
        UUID planId,
        UUID actorUserId,
        String name,
        int staffLimit,
        int productLimit,
        BigDecimal pricePerMonth,
        boolean isActive
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        var before = shopProvisioningPort.findPlanById(planId)
            .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Không tìm thấy gói dịch vụ"));

        var updated = shopProvisioningPort.updatePlan(
            planId,
            name.trim(),
            staffLimit,
            productLimit,
            pricePerMonth,
            isActive
        );

        shopProvisioningPort.recordAuditLog(
            null,
            actorUserId,
            "PLATFORM_UPDATE_PLAN",
            "SAAS_PLAN",
            planId,
            Map.of(
                "name", before.name(),
                "staffLimit", before.staffLimit(),
                "productLimit", before.productLimit(),
                "pricePerMonth", before.pricePerMonth(),
                "isActive", before.isActive()
            ),
            Map.of(
                "name", updated.name(),
                "staffLimit", updated.staffLimit(),
                "productLimit", updated.productLimit(),
                "pricePerMonth", updated.pricePerMonth(),
                "isActive", updated.isActive()
            )
        );
        return updated;
    }

    @Transactional
    public PlatformShopSummary extendShopSubscription(
        UUID shopId,
        UUID actorUserId,
        Integer addMonths,
        Instant newEndsAt,
        String targetStatus,
        String reason
    ) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        Shop shop = shopRepository.findById(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Instant now = Instant.now(clock);
        var currentQuotaOpt = shopProvisioningPort.findShopQuota(shopId);
        Instant currentEndsAt = currentQuotaOpt
            .map(ShopProvisioningPort.ShopQuotaInfo::endsAt)
            .orElse(now);

        Instant resolvedEndsAt;
        if (newEndsAt != null) {
            resolvedEndsAt = newEndsAt;
        } else if (addMonths != null) {
            Instant base = currentEndsAt.isAfter(now) ? currentEndsAt : now;
            resolvedEndsAt = base.atOffset(ZoneOffset.UTC).plusMonths(addMonths).toInstant();
        } else {
            throw new BusinessRuleException("INVALID_SUBSCRIPTION_EXTENSION", "Vui lòng chọn số tháng gia hạn hoặc ngày hết hạn mới");
        }

        if (!resolvedEndsAt.isAfter(now)) {
            throw new BusinessRuleException("INVALID_SUBSCRIPTION_END_DATE", "Ngày hết hạn mới phải ở tương lai");
        }

        String resolvedStatus = (targetStatus != null && !targetStatus.isBlank())
            ? targetStatus.trim().toUpperCase()
            : currentQuotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::status).orElse("ACTIVE");
        if (!"ACTIVE".equals(resolvedStatus) && !"TRIALING".equals(resolvedStatus)) {
            throw new BusinessRuleException("INVALID_SUBSCRIPTION_STATUS", "Trạng thái gia hạn chỉ hỗ trợ ACTIVE hoặc TRIALING");
        }

        shopProvisioningPort.extendLatestSubscription(shopId, resolvedEndsAt, resolvedStatus, now);

        shopProvisioningPort.recordAuditLog(
            shopId,
            actorUserId,
            "PLATFORM_EXTEND_SUBSCRIPTION",
            "SHOP",
            shopId,
            Map.of("endsAt", currentEndsAt.toString(), "status", currentQuotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::status).orElse("TRIALING")),
            Map.of("endsAt", resolvedEndsAt.toString(), "status", resolvedStatus, "reason", reason == null ? "" : reason.trim())
        );

        return toSummary(shop);
    }

    @Transactional
    public PlatformShopSummary updateShopStatus(UUID shopId, UUID actorUserId, ShopStatus newStatus) {
        return updateShopStatus(shopId, actorUserId, newStatus, null);
    }

    @Transactional
    public PlatformShopSummary updateShopStatus(UUID shopId, UUID actorUserId, ShopStatus newStatus, String reason) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        if (newStatus != ShopStatus.ACTIVE && newStatus != ShopStatus.SUSPENDED) {
            throw new BusinessRuleException("INVALID_SHOP_STATUS", "Trạng thái cửa hàng chỉ hỗ trợ ACTIVE hoặc SUSPENDED");
        }

        Shop current = shopRepository.findById(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Shop updated = shopRepository.save(new Shop(
            current.id(),
            current.slug(),
            current.name(),
            newStatus,
            current.ownerUserId(),
            current.createdAt()
        ));

        shopProvisioningPort.recordAuditLog(
            shopId,
            actorUserId,
            "PLATFORM_CHANGE_SHOP_STATUS",
            "SHOP",
            shopId,
            Map.of("status", current.status().name()),
            Map.of("status", newStatus.name(), "reason", reason == null ? "" : reason.trim())
        );

        return toSummary(updated);
    }

    @Transactional
    public PlatformShopSummary updateShopPlan(UUID shopId, UUID actorUserId, String planCode, String reason) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        Shop shop = shopRepository.findById(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        String normalizedCode = planCode == null ? "" : planCode.trim();
        ShopProvisioningPort.SaasPlanInfo targetPlan = shopProvisioningPort.findActivePlanByCode(normalizedCode)
            .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Không tìm thấy gói dịch vụ"));

        String oldPlanCode = shopProvisioningPort.findShopQuota(shopId)
            .map(ShopProvisioningPort.ShopQuotaInfo::planCode)
            .orElse("TRIAL");

        shopProvisioningPort.updateShopPlan(shopId, targetPlan.id(), targetPlan.code(), Instant.now(clock));

        PlatformShopSummary summary = toSummary(shop);
        List<String> warnings = summary.quotaWarnings();

        shopProvisioningPort.recordAuditLog(
            shopId,
            actorUserId,
            "PLATFORM_CHANGE_PLAN",
            "SHOP",
            shopId,
            Map.of("planCode", oldPlanCode),
            Map.of(
                "planCode", targetPlan.code(),
                "reason", reason == null ? "" : reason.trim(),
                "quotaWarnings", String.join(" | ", warnings)
            )
        );

        if (!warnings.isEmpty()) {
            eventPublisher.publishEvent(new ShopPlanQuotaExceededEvent(shopId, targetPlan.code(), warnings));
        }

        return summary;
    }

    private PlatformShopSummary toSummary(Shop shop) {
        AppUser owner = appUserRepository.findById(shop.ownerUserId()).orElse(null);
        var quotaOpt = shopProvisioningPort.findShopQuota(shop.id());
        long staffUsed = quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::staffUsed).orElse(0L);
        int staffLimit = quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::staffLimit).orElse(0);
        long productUsed = quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::productUsed).orElse(0L);
        int productLimit = quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::productLimit).orElse(0);

        List<String> warnings = new ArrayList<>();
        if (staffLimit > 0 && staffUsed > staffLimit) {
            warnings.add("Số nhân sự hiện tại (" + staffUsed + ") vượt hạn mức gói mới (" + staffLimit + ").");
        }
        if (productLimit > 0 && productUsed > productLimit) {
            warnings.add("Số sản phẩm hiện tại (" + productUsed + ") vượt hạn mức gói mới (" + productLimit + ").");
        }

        return new PlatformShopSummary(
            shop.id(),
            shop.slug(),
            shop.name(),
            shop.status(),
            shop.ownerUserId(),
            owner != null ? owner.getEmail() : "",
            owner != null ? owner.getDisplayName() : "",
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::planCode).orElse("TRIAL"),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::status).orElse("TRIALING"),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::endsAt).orElse(null),
            staffUsed,
            staffLimit,
            productUsed,
            productLimit,
            shop.createdAt(),
            List.copyOf(warnings)
        );
    }
}
