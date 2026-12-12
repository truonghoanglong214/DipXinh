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
     * Verifies that the authenticated user is a configured Platform Admin.
     */
    void requirePlatformAdmin(UUID userId);
}
