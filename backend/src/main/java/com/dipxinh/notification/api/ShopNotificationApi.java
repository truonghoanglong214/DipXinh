package com.dipxinh.notification.api;

import java.util.Map;
import java.util.UUID;

/**
 * Public in-app notification contract exposed by notification module.
 */
public interface ShopNotificationApi {

    /**
     * Dispatches an IN_APP notification to all active staff members of the shop,
     * deduplicated per (templateCode, aggregateId, recipientUserId).
     */
    void notifyShopStaff(
        UUID shopId,
        String templateCode,
        UUID aggregateId,
        Map<String, Object> payload
    );
}
