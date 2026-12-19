package com.dipxinh.shared.event;

import java.util.Map;
import java.util.UUID;

public record ShopNotificationRequestEvent(
    UUID shopId,
    String templateCode,
    UUID aggregateId,
    Map<String, Object> payload
) {
}
