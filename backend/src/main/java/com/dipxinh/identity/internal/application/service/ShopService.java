package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.internal.application.exception.SlugAlreadyExistsException;
import com.dipxinh.identity.internal.application.port.out.ShopMembershipRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.application.port.out.ShopRoleRepository;
import com.dipxinh.identity.internal.application.port.out.ShopSettingRepository;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopMembership;
import com.dipxinh.identity.internal.domain.ShopRole;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.identity.internal.domain.ShopStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ShopService {

    public record MyShopItem(Shop shop, String roleCode, String storefrontTheme) {}

    private final ShopRepository shopRepository;
    private final ShopSettingRepository settingRepository;
    private final ShopRoleRepository shopRoleRepository;
    private final ShopMembershipRepository membershipRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final Clock clock;

    public ShopService(
        ShopRepository shopRepository,
        ShopSettingRepository settingRepository,
        ShopRoleRepository shopRoleRepository,
        ShopMembershipRepository membershipRepository,
        ShopProvisioningPort shopProvisioningPort,
        Clock clock
    ) {
        this.shopRepository = shopRepository;
        this.settingRepository = settingRepository;
        this.shopRoleRepository = shopRoleRepository;
        this.membershipRepository = membershipRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.clock = clock;
    }

    @Transactional
    public Shop createShop(UUID ownerUserId, String name, String slug) {
        String normalizedSlug = slug.trim().toLowerCase(Locale.ROOT);

        if (shopRepository.existsBySlug(normalizedSlug)) {
            throw new SlugAlreadyExistsException("Slug's path: " + normalizedSlug + " already existed");
        }

        Instant now = Instant.now(clock);
        Shop newShop = new Shop(
            null,
            normalizedSlug,
            name,
            ShopStatus.ACTIVE,
            ownerUserId,
            now
        );

        Shop saved = shopRepository.save(newShop);
        settingRepository.save(ShopSettings.defaultSettings(saved.id()));

        ShopRole ownerRole = null;
        for (ShopRoleCode roleCode : ShopRoleCode.values()) {
            ShopRole savedRole = shopRoleRepository.save(
                new ShopRole(null, saved.id(), roleCode.name(), roleCode.getDisplayName())
            );
            if (roleCode == ShopRoleCode.OWNER) {
                ownerRole = savedRole;
            }
        }

        membershipRepository.save(
            new ShopMembership(null, saved.id(), ownerUserId, ownerRole.id(), "ACTIVE", now)
        );
        shopProvisioningPort.initializeDefaultFittingAndSubscription(saved.id(), now);

        return saved;
    }

    @Transactional(readOnly = true)
    public List<MyShopItem> getMyShopsWithRole(UUID userId) {
        List<ShopMembership> memberships = membershipRepository.findAllByUserIdAndStatus(userId, "ACTIVE");
        if (memberships.isEmpty()) {
            return List.of();
        }

        Map<UUID, String> roleCodeById = shopRoleRepository.findAllByIds(
                memberships.stream().map(ShopMembership::roleId).toList()
            ).stream()
            .collect(Collectors.toMap(ShopRole::id, ShopRole::code));

        return memberships.stream()
            .map(m -> shopRepository.findById(m.shopId())
                .map(shop -> new MyShopItem(
                    shop,
                    roleCodeById.getOrDefault(m.roleId(), ShopRoleCode.STAFF.name()),
                    settingRepository.findByShopId(shop.id())
                        .map(ShopSettings::storefrontTheme)
                        .orElse(ShopSettings.DEFAULT_STOREFRONT_THEME)
                ))
                .orElse(null))
            .filter(Objects::nonNull)
            .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Shop> getBySlug(String slug) {
        return shopRepository.findBySlug(slug.trim().toLowerCase(Locale.ROOT));
    }
}
