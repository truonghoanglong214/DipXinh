package com.dipxinh.booking.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(
    name = "rental_order_items",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_rental_order_items_shop_id", columnNames = {"shop_id", "id"})
    }
)
public class RentalOrderItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "product_title", length = 220)
    private String productTitle;

    @Column(name = "variant_sku", length = 90)
    private String variantSku;

    @Column(name = "size_label", length = 40)
    private String sizeLabel;

    @Column(name = "color_label", length = 80)
    private String colorLabel;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "agreed_unit_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal agreedUnitPrice;

    @Column(name = "rental_base_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal rentalBasePrice = BigDecimal.ZERO;

    @Column(name = "rental_base_days", nullable = false)
    private int rentalBaseDays = 1;

    @Column(name = "rental_extra_day_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal rentalExtraDayPrice = BigDecimal.ZERO;

    @Column(name = "deposit_per_unit", nullable = false, precision = 14, scale = 2)
    private BigDecimal depositPerUnit = BigDecimal.ZERO;

    @Column(name = "line_rental_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineRentalTotal = BigDecimal.ZERO;

    @Column(name = "line_deposit_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineDepositTotal = BigDecimal.ZERO;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot", nullable = false, columnDefinition = "jsonb")
    private String snapshot = "{}";

    protected RentalOrderItemEntity() {}

    public RentalOrderItemEntity(
        UUID shopId,
        UUID orderId,
        UUID variantId,
        UUID productId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        int quantity,
        BigDecimal agreedUnitPrice,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal depositPerUnit,
        BigDecimal lineRentalTotal,
        BigDecimal lineDepositTotal
    ) {
        this.shopId = shopId;
        this.orderId = orderId;
        this.variantId = variantId;
        this.productId = productId;
        this.productTitle = productTitle;
        this.variantSku = variantSku;
        this.sizeLabel = sizeLabel;
        this.colorLabel = colorLabel;
        this.quantity = quantity;
        this.agreedUnitPrice = agreedUnitPrice;
        this.rentalBasePrice = rentalBasePrice != null ? rentalBasePrice : BigDecimal.ZERO;
        this.rentalBaseDays = Math.max(1, rentalBaseDays);
        this.rentalExtraDayPrice = rentalExtraDayPrice != null ? rentalExtraDayPrice : BigDecimal.ZERO;
        this.depositPerUnit = depositPerUnit != null ? depositPerUnit : BigDecimal.ZERO;
        this.lineRentalTotal = lineRentalTotal != null ? lineRentalTotal : BigDecimal.ZERO;
        this.lineDepositTotal = lineDepositTotal != null ? lineDepositTotal : BigDecimal.ZERO;
        this.snapshot = "{}";
    }

    public void swapVariant(UUID newVariantId, String newSku, String newSizeLabel, String newColorLabel) {
        this.variantId = newVariantId;
        this.variantSku = newSku;
        this.sizeLabel = newSizeLabel;
        this.colorLabel = newColorLabel;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getOrderId() { return orderId; }
    public UUID getVariantId() { return variantId; }
    public UUID getProductId() { return productId; }
    public String getProductTitle() { return productTitle; }
    public String getVariantSku() { return variantSku; }
    public String getSizeLabel() { return sizeLabel; }
    public String getColorLabel() { return colorLabel; }
    public int getQuantity() { return quantity; }
    public BigDecimal getAgreedUnitPrice() { return agreedUnitPrice; }
    public BigDecimal getRentalBasePrice() { return rentalBasePrice; }
    public int getRentalBaseDays() { return rentalBaseDays; }
    public BigDecimal getRentalExtraDayPrice() { return rentalExtraDayPrice; }
    public BigDecimal getDepositPerUnit() { return depositPerUnit; }
    public BigDecimal getLineRentalTotal() { return lineRentalTotal; }
    public BigDecimal getLineDepositTotal() { return lineDepositTotal; }
}
