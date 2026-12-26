package com.dipxinh.identity.internal.web.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ShopSettingsResponse(
    UUID shopId,
    String currency,
    String timeZone,
    boolean storeEnabled,
    String storefrontTheme,
    String businessHours,
    String bankAccountInfo,
    int postReturnBufferHours,
    int lateReturnGraceMinutes,
    int verificationHoldHours,
    int codConfirmationHours,
    int pickupNoShowHours,
    int saleReturnWindowDays,
    BigDecimal shippingFee,
    BigDecimal freeShippingThreshold,
    boolean aiStylistEnabled,
    String aiStylistPersona,
    int aiMonthlyTurnLimit
) {}
