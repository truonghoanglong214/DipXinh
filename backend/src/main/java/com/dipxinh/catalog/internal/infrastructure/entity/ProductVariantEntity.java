package com.dipxinh.catalog.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(
    name = "product_variants",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_product_variants_shop_id", columnNames = {"shop_id", "id"}),
        @UniqueConstraint(name = "uk_product_variants_shop_sku", columnNames = {"shop_id", "variant_sku"})
    }
)
public class ProductVariantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "variant_sku", nullable = false, length = 90)
    private String variantSku;

    @Column(name = "size_label", length = 40)
    private String sizeLabel;

    @Column(name = "color_label", length = 80)
    private String colorLabel;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "garment_measurements", nullable = false, columnDefinition = "jsonb")
    private String garmentMeasurements = "{}";

    @Column(name = "rental_base_price", precision = 14, scale = 2)
    private BigDecimal rentalBasePrice;

    @Column(name = "rental_base_days", nullable = false)
    private int rentalBaseDays = 1;

    @Column(name = "rental_extra_day_price", precision = 14, scale = 2)
    private BigDecimal rentalExtraDayPrice;

    @Column(name = "security_deposit_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal securityDepositAmount = BigDecimal.ZERO;

    @Column(name = "sale_price", precision = 14, scale = 2)
    private BigDecimal salePrice;

    @Column(name = "compare_at_sale_price", precision = 14, scale = 2)
    private BigDecimal compareAtSalePrice;

    protected ProductVariantEntity() {}

    public ProductVariantEntity(
        UUID shopId,
        UUID productId,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        String garmentMeasurements,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal securityDepositAmount,
        BigDecimal salePrice,
        BigDecimal compareAtSalePrice
    ) {
        this.shopId = shopId;
        this.productId = productId;
        this.variantSku = variantSku;
        this.sizeLabel = sizeLabel;
        this.colorLabel = colorLabel;
        this.garmentMeasurements = garmentMeasurements != null ? garmentMeasurements : "{}";
        this.rentalBasePrice = rentalBasePrice;
        this.rentalBaseDays = Math.max(1, rentalBaseDays);
        this.rentalExtraDayPrice = rentalExtraDayPrice;
        this.securityDepositAmount = securityDepositAmount != null ? securityDepositAmount : BigDecimal.ZERO;
        this.salePrice = salePrice;
        this.compareAtSalePrice = compareAtSalePrice;
    }

    public void update(
        String sizeLabel,
        String colorLabel,
        String garmentMeasurements,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal securityDepositAmount,
        BigDecimal salePrice,
        BigDecimal compareAtSalePrice
    ) {
        this.sizeLabel = sizeLabel;
        this.colorLabel = colorLabel;
        if (garmentMeasurements != null) {
            this.garmentMeasurements = garmentMeasurements;
        }
        this.rentalBasePrice = rentalBasePrice;
        this.rentalBaseDays = Math.max(1, rentalBaseDays);
        this.rentalExtraDayPrice = rentalExtraDayPrice;
        this.securityDepositAmount = securityDepositAmount != null ? securityDepositAmount : BigDecimal.ZERO;
        this.salePrice = salePrice;
        this.compareAtSalePrice = compareAtSalePrice;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getProductId() { return productId; }
    public String getVariantSku() { return variantSku; }
    public String getSizeLabel() { return sizeLabel; }
    public String getColorLabel() { return colorLabel; }
    public String getGarmentMeasurements() { return garmentMeasurements; }
    public BigDecimal getRentalBasePrice() { return rentalBasePrice; }
    public int getRentalBaseDays() { return rentalBaseDays; }
    public BigDecimal getRentalExtraDayPrice() { return rentalExtraDayPrice; }
    public BigDecimal getSecurityDepositAmount() { return securityDepositAmount; }
    public BigDecimal getSalePrice() { return salePrice; }
    public BigDecimal getCompareAtSalePrice() { return compareAtSalePrice; }
}
