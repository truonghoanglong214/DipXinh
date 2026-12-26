package com.dipxinh.identity.internal.domain;

import java.math.BigDecimal;
import java.util.UUID;

public record ShopSettings(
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
) {
    public static final String DEFAULT_CURRENCY = "VND";
    public static final String DEFAULT_TIME_ZONE = "Asia/Ho_Chi_Minh";
    public static final String DEFAULT_STOREFRONT_THEME = "{\"primaryColor\": \"#713F4B\", \"accentColor\": \"#A46877\", \"fontFamily\": \"Be Vietnam Pro\"}";
    public static final String DEFAULT_BUSINESS_HOURS = "{\"open\": \"09:00\", \"close\": \"21:00\"}";
    public static final String DEFAULT_BANK_ACCOUNT_INFO = "{}";
    public static final int DEFAULT_POST_RETURN_BUFFER_HOURS = 24;
    public static final int DEFAULT_LATE_RETURN_GRACE_MINUTES = 60;
    public static final int DEFAULT_VERIFICATION_HOLD_HOURS = 12;
    public static final int DEFAULT_COD_CONFIRMATION_HOURS = 24;
    public static final int DEFAULT_PICKUP_NO_SHOW_HOURS = 6;
    public static final int DEFAULT_SALE_RETURN_WINDOW_DAYS = 7;
    public static final int DEFAULT_AI_MONTHLY_TURN_LIMIT = 500;

    public static ShopSettings defaultSettings(UUID shopId) {
        return new ShopSettings(
            shopId,
            DEFAULT_CURRENCY,
            DEFAULT_TIME_ZONE,
            true,
            DEFAULT_STOREFRONT_THEME,
            DEFAULT_BUSINESS_HOURS,
            DEFAULT_BANK_ACCOUNT_INFO,
            DEFAULT_POST_RETURN_BUFFER_HOURS,
            DEFAULT_LATE_RETURN_GRACE_MINUTES,
            DEFAULT_VERIFICATION_HOLD_HOURS,
            DEFAULT_COD_CONFIRMATION_HOURS,
            DEFAULT_PICKUP_NO_SHOW_HOURS,
            DEFAULT_SALE_RETURN_WINDOW_DAYS,
            BigDecimal.ZERO,
            null,
            true,
            null,
            DEFAULT_AI_MONTHLY_TURN_LIMIT
        );
    }
}
