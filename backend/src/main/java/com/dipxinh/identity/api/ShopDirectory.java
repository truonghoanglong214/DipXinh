package com.dipxinh.identity.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public read-only shop lookup & quota contract exposed by the identity module.
 */
public interface ShopDirectory {

    record PublicShopInfo(
        UUID id,
        String slug,
        String name,
        boolean storeEnabled,
        int postReturnBufferHours
    ) {}

    record ShopOperationalInfo(
        UUID id,
        String slug,
        String name,
        boolean storeEnabled,
        int postReturnBufferHours,
        int lateReturnGraceMinutes,
        int verificationHoldHours,
        int codConfirmationHours,
        int pickupNoShowHours,
        int saleReturnWindowDays,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold,
        String bankAccountInfo,
        String businessHours,
        String timeZone,
        String storefrontTheme,
        boolean aiStylistEnabled,
        String aiStylistPersona,
        int aiMonthlyTurnLimit
    ) {
        public ShopOperationalInfo(
            UUID id,
            String slug,
            String name,
            boolean storeEnabled,
            int postReturnBufferHours,
            int lateReturnGraceMinutes,
            BigDecimal shippingFee,
            BigDecimal freeShippingThreshold,
            String bankAccountInfo,
            String businessHours,
            String timeZone,
            String storefrontTheme,
            boolean aiStylistEnabled,
            String aiStylistPersona,
            int aiMonthlyTurnLimit
        ) {
            this(
                id, slug, name, storeEnabled, postReturnBufferHours, lateReturnGraceMinutes,
                12, 24, 6, 7, shippingFee, freeShippingThreshold, bankAccountInfo, businessHours,
                timeZone, storefrontTheme, aiStylistEnabled, aiStylistPersona, aiMonthlyTurnLimit
            );
        }
    }

    Optional<PublicShopInfo> findActiveStorefrontBySlug(String slug);

    Optional<ShopOperationalInfo> findActiveStorefrontOperationalBySlug(String slug);

    Optional<ShopOperationalInfo> findOperationalInfoByShopId(UUID shopId);

    Optional<Integer> findProductLimit(UUID shopId);

    List<UUID> findActiveStaffUserIds(UUID shopId);
}
