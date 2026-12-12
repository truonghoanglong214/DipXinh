package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopStatus;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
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
        long staffUsed,
        int staffLimit,
        long productUsed,
        int productLimit,
        Instant createdAt
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopRepository shopRepository;
    private final AppUserRepository appUserRepository;
    private final ShopProvisioningPort shopProvisioningPort;

    public PlatformShopService(
        TenantGuard tenantGuard,
        ShopRepository shopRepository,
        AppUserRepository appUserRepository,
        ShopProvisioningPort shopProvisioningPort
    ) {
        this.tenantGuard = tenantGuard;
        this.shopRepository = shopRepository;
        this.appUserRepository = appUserRepository;
        this.shopProvisioningPort = shopProvisioningPort;
    }

    @Transactional(readOnly = true)
    public List<PlatformShopSummary> listAllShops(UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        return shopRepository.findAll().stream()
            .map(this::toSummary)
            .toList();
    }

    @Transactional
    public PlatformShopSummary updateShopStatus(UUID shopId, UUID actorUserId, ShopStatus newStatus) {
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

        return toSummary(updated);
    }

    private PlatformShopSummary toSummary(Shop shop) {
        AppUser owner = appUserRepository.findById(shop.ownerUserId()).orElse(null);
        var quotaOpt = shopProvisioningPort.findShopQuota(shop.id());

        return new PlatformShopSummary(
            shop.id(),
            shop.slug(),
            shop.name(),
            shop.status(),
            shop.ownerUserId(),
            owner != null ? owner.getEmail() : "",
            owner != null ? owner.getDisplayName() : "",
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::planCode).orElse("TRIAL"),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::staffUsed).orElse(0L),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::staffLimit).orElse(0),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::productUsed).orElse(0L),
            quotaOpt.map(ShopProvisioningPort.ShopQuotaInfo::productLimit).orElse(0),
            shop.createdAt()
        );
    }
}
