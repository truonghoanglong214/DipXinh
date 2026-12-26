package com.dipxinh.identity.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "shop_settings")
public class ShopSettingsEntity {

    @Id
    @Column(name = "shop_id")
    private UUID shopId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "VND";

    @Column(name = "time_zone", nullable = false, length = 60)
    private String timeZone = "Asia/Ho_Chi_Minh";

    @Column(name = "store_enabled", nullable = false)
    private boolean storeEnabled = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "storefront_theme", nullable = false, columnDefinition = "jsonb")
    private String storefrontTheme = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "business_hours", nullable = false, columnDefinition = "jsonb")
    private String businessHours = "{\"open\":\"09:00\",\"close\":\"21:00\"}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "bank_account_info", nullable = false, columnDefinition = "jsonb")
    private String bankAccountInfo = "{}";

    @Column(name = "post_return_buffer_hours", nullable = false)
    private int postReturnBufferHours = 24;

    @Column(name = "late_return_grace_minutes", nullable = false)
    private int lateReturnGraceMinutes = 60;

    @Column(name = "verification_hold_hours", nullable = false)
    private int verificationHoldHours = 12;

    @Column(name = "cod_confirmation_hours", nullable = false)
    private int codConfirmationHours = 24;

    @Column(name = "pickup_no_show_hours", nullable = false)
    private int pickupNoShowHours = 6;

    @Column(name = "sale_return_window_days", nullable = false)
    private int saleReturnWindowDays = 7;

    @Column(name = "shipping_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "free_shipping_threshold", precision = 14, scale = 2)
    private BigDecimal freeShippingThreshold;

    @Column(name = "ai_stylist_enabled", nullable = false)
    private boolean aiStylistEnabled = true;

    @Column(name = "ai_stylist_persona", columnDefinition = "text")
    private String aiStylistPersona;

    @Column(name = "ai_monthly_turn_limit", nullable = false)
    private int aiMonthlyTurnLimit = 500;

    protected ShopSettingsEntity() {}

    public ShopSettingsEntity(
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
        this.shopId = shopId;
        this.currency = currency != null ? currency : "VND";
        this.timeZone = timeZone != null ? timeZone : "Asia/Ho_Chi_Minh";
        this.storeEnabled = storeEnabled;
        this.storefrontTheme = storefrontTheme != null ? storefrontTheme : "{}";
        this.businessHours = businessHours != null ? businessHours : "{\"open\":\"09:00\",\"close\":\"21:00\"}";
        this.bankAccountInfo = bankAccountInfo != null ? bankAccountInfo : "{}";
        this.postReturnBufferHours = postReturnBufferHours;
        this.lateReturnGraceMinutes = lateReturnGraceMinutes;
        this.verificationHoldHours = verificationHoldHours;
        this.codConfirmationHours = codConfirmationHours;
        this.pickupNoShowHours = pickupNoShowHours;
        this.saleReturnWindowDays = saleReturnWindowDays;
        this.shippingFee = shippingFee != null ? shippingFee : BigDecimal.ZERO;
        this.freeShippingThreshold = freeShippingThreshold;
        this.aiStylistEnabled = aiStylistEnabled;
        this.aiStylistPersona = aiStylistPersona;
        this.aiMonthlyTurnLimit = aiMonthlyTurnLimit;
    }

    public void update(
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
        String aiStylistPersona
    ) {
        this.currency = currency;
        this.timeZone = timeZone;
        this.storeEnabled = storeEnabled;
        this.storefrontTheme = storefrontTheme;
        this.businessHours = businessHours;
        this.bankAccountInfo = bankAccountInfo;
        this.postReturnBufferHours = postReturnBufferHours;
        this.lateReturnGraceMinutes = lateReturnGraceMinutes;
        this.verificationHoldHours = verificationHoldHours;
        this.codConfirmationHours = codConfirmationHours;
        this.pickupNoShowHours = pickupNoShowHours;
        this.saleReturnWindowDays = saleReturnWindowDays;
        this.shippingFee = shippingFee != null ? shippingFee : BigDecimal.ZERO;
        this.freeShippingThreshold = freeShippingThreshold;
        this.aiStylistEnabled = aiStylistEnabled;
        this.aiStylistPersona = aiStylistPersona;
    }

    public UUID getShopId() { return shopId; }
    public String getCurrency() { return currency; }
    public String getTimeZone() { return timeZone; }
    public boolean isStoreEnabled() { return storeEnabled; }
    public String getStorefrontTheme() { return storefrontTheme; }
    public String getBusinessHours() { return businessHours; }
    public String getBankAccountInfo() { return bankAccountInfo; }
    public int getPostReturnBufferHours() { return postReturnBufferHours; }
    public int getLateReturnGraceMinutes() { return lateReturnGraceMinutes; }
    public int getVerificationHoldHours() { return verificationHoldHours; }
    public int getCodConfirmationHours() { return codConfirmationHours; }
    public int getPickupNoShowHours() { return pickupNoShowHours; }
    public int getSaleReturnWindowDays() { return saleReturnWindowDays; }
    public BigDecimal getShippingFee() { return shippingFee; }
    public BigDecimal getFreeShippingThreshold() { return freeShippingThreshold; }
    public boolean isAiStylistEnabled() { return aiStylistEnabled; }
    public String getAiStylistPersona() { return aiStylistPersona; }
    public int getAiMonthlyTurnLimit() { return aiMonthlyTurnLimit; }
}
