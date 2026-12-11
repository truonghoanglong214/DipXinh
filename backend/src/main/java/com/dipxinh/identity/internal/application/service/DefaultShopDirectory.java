package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.application.port.out.ShopSettingRepository;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.identity.internal.domain.ShopStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class DefaultShopDirectory implements ShopDirectory {

    private final ShopRepository shopRepository;
    private final ShopSettingRepository shopSettingRepository;
    private final ShopProvisioningPort shopProvisioningPort;

    public DefaultShopDirectory(
        ShopRepository shopRepository,
        ShopSettingRepository shopSettingRepository,
        ShopProvisioningPort shopProvisioningPort
    ) {
        this.shopRepository = shopRepository;
        this.shopSettingRepository = shopSettingRepository;
        this.shopProvisioningPort = shopProvisioningPort;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PublicShopInfo> findActiveStorefrontBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        return shopRepository.findBySlug(slug.trim().toLowerCase(Locale.ROOT))
            .filter(shop -> shop.status() != ShopStatus.SUSPENDED)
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
    public Optional<Integer> findProductLimit(UUID shopId) {
        return shopProvisioningPort.findShopQuota(shopId)
            .map(ShopProvisioningPort.ShopQuotaInfo::productLimit);
    }
}
