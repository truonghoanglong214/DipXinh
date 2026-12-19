package com.dipxinh.identity.internal.web.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record StorefrontShopResponse(
    UUID id,
    String slug,
    String name,
    String status,
    String timeZone,
    String storefrontTheme,
    String businessHours,
    int postReturnBufferHours,
    int lateReturnGraceMinutes,
    BigDecimal shippingFee,
    BigDecimal freeShippingThreshold,
    boolean bankConfigured
) {
}
