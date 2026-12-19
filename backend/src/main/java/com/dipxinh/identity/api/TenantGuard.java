package com.dipxinh.identity.api;

import java.util.UUID;

/**
 * Public tenant authorization guard exposed by the identity module.
 * All domain modules (catalog, inventory, booking, operations, sales, saas, reporting)
 * must call this guard before accessing or mutating shop-scoped resources.
 */
public interface TenantGuard {

    /**
     * Verifies that the shop exists, is not SUSPENDED, the user has an ACTIVE membership
     * in the shop, and their role satisfies at least {@code minimumRole}.
     *
     * @return the user's resolved {@link ShopRoleCode} in the shop
     */
    ShopRoleCode requireRole(UUID shopId, UUID userId, ShopRoleCode minimumRole);

    /**
     * Verifies shop is ACTIVE, subscription is not RESTRICTED/CANCELLED, and user has at least {@code minimumRole}.
     * Used on creation endpoints (walk-in orders, POS sales, create product, invite staff).
     */
    ShopRoleCode requireActiveSubscriptionForCreate(UUID shopId, UUID userId, ShopRoleCode minimumRole);

    /**
     * Verifies shop exists and user has at least {@code minimumRole}, even when shop is SUSPENDED or RESTRICTED.
     * Used on read endpoints and existing-order settlement/return/refund endpoints so customer deposits
     * can always be returned.
     */
    ShopRoleCode requireRoleAllowingSuspendedSettlement(UUID shopId, UUID userId, ShopRoleCode minimumRole);

    /**
     * Verifies that the authenticated user is a configured Platform Admin.
     */
    void requirePlatformAdmin(UUID userId);
}
