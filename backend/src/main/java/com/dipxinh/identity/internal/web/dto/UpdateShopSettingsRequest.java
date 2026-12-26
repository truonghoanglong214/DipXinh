package com.dipxinh.identity.internal.web.dto;

import java.math.BigDecimal;

public record UpdateShopSettingsRequest(
    String currency,
    String timeZone,
    Boolean storeEnabled,
    String storefrontTheme,
    String businessHours,
    String bankAccountInfo,
    Integer postReturnBufferHours,
    Integer lateReturnGraceMinutes,
    Integer verificationHoldHours,
    Integer codConfirmationHours,
    Integer pickupNoShowHours,
    Integer saleReturnWindowDays,
    BigDecimal shippingFee,
    BigDecimal freeShippingThreshold,
    Boolean aiStylistEnabled,
    String aiStylistPersona
) {}
