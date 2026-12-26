package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.internal.application.port.out.ShopMembershipRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.application.port.out.ShopSettingRepository;
import com.dipxinh.identity.internal.domain.ShopMembership;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.identity.internal.domain.ShopStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class DefaultShopDirectory implements ShopDirectory {

    private final ShopRepository shopRepository;
    private final ShopSettingRepository shopSettingRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final ShopMembershipRepository shopMembershipRepository;

    public DefaultShopDirectory(
        ShopRepository shopRepository,
        ShopSettingRepository shopSettingRepository,
        ShopProvisioningPort shopProvisioningPort,
        ShopMembershipRepository shopMembershipRepository
    ) {
        this.shopRepository = shopRepository;
        this.shopSettingRepository = shopSettingRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.shopMembershipRepository = shopMembershipRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PublicShopInfo> findActiveStorefrontBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        return shopRepository.findBySlug(slug.trim().toLowerCase(Locale.ROOT))
            .filter(shop -> shop.status() != ShopStatus.SUSPENDED)
            .filter(shop -> isStorefrontSubscriptionAllowed(shop.id()))
            .map(shop -> {
                ShopSettings settings = shopSettingRepository.findByShopId(shop.id())
                    .orElseGet(() -> ShopSettings.defaultSettings(shop.id()));
                return new PublicShopInfo(
                    shop.id(),
                    shop.slug(),
                    shop.name(),
                    settings.storeEnabled(),
                    settings.postReturnBufferHours()
                );
            })
            .filter(PublicShopInfo::storeEnabled);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ShopOperationalInfo> findActiveStorefrontOperationalBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        return shopRepository.findBySlug(slug.trim().toLowerCase(Locale.ROOT))
            .filter(shop -> shop.status() != ShopStatus.SUSPENDED)
            .filter(shop -> isStorefrontSubscriptionAllowed(shop.id()))
            .map(shop -> toOperationalInfo(shop))
            .filter(ShopOperationalInfo::storeEnabled);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ShopOperationalInfo> findOperationalInfoByShopId(UUID shopId) {
        if (shopId == null) {
            return Optional.empty();
        }
        return shopRepository.findById(shopId)
            .map(this::toOperationalInfo);
    }

    private boolean isStorefrontSubscriptionAllowed(UUID shopId) {
        return shopProvisioningPort.findShopQuota(shopId)
            .map(quota -> {
                String status = quota.status();
                return !"RESTRICTED".equalsIgnoreCase(status) && !"CANCELLED".equalsIgnoreCase(status);
            })
            .orElse(true);
    }

    private ShopOperationalInfo toOperationalInfo(com.dipxinh.identity.internal.domain.Shop shop) {
        ShopSettings settings = shopSettingRepository.findByShopId(shop.id())
            .orElseGet(() -> ShopSettings.defaultSettings(shop.id()));
        return new ShopOperationalInfo(
            shop.id(),
            shop.slug(),
            shop.name(),
            settings.storeEnabled(),
            settings.postReturnBufferHours(),
            settings.lateReturnGraceMinutes(),
            settings.verificationHoldHours(),
            settings.codConfirmationHours(),
            settings.pickupNoShowHours(),
            settings.saleReturnWindowDays(),
            settings.shippingFee(),
            settings.freeShippingThreshold(),
            settings.bankAccountInfo(),
            settings.businessHours(),
            settings.timeZone(),
            settings.storefrontTheme(),
            settings.aiStylistEnabled(),
            settings.aiStylistPersona(),
            settings.aiMonthlyTurnLimit()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Integer> findProductLimit(UUID shopId) {
        return shopProvisioningPort.findShopQuota(shopId)
            .map(ShopProvisioningPort.ShopQuotaInfo::productLimit);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findActiveStaffUserIds(UUID shopId) {
        if (shopId == null) {
            return List.of();
        }
        return shopMembershipRepository.findAllByShopId(shopId).stream()
            .filter(ShopMembership::isActive)
            .map(ShopMembership::userId)
            .distinct()
            .toList();
    }
}
