package com.dipxinh.sales.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "sale_order_items")
public class SaleOrderItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "product_title", nullable = false, length = 220)
    private String productTitle;

    @Column(name = "variant_sku", length = 90)
    private String variantSku;

    @Column(name = "size_label", length = 40)
    private String sizeLabel;

    @Column(name = "color_label", length = 80)
    private String colorLabel;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "refunded_quantity", nullable = false)
    private int refundedQuantity = 0;

    @Column(name = "unit_sale_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal unitSalePrice;

    @Column(name = "line_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineTotal;

    protected SaleOrderItemEntity() {}

    public SaleOrderItemEntity(
        UUID shopId,
        UUID orderId,
        UUID variantId,
        UUID productId,
        String productTitle,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        int quantity,
        BigDecimal unitSalePrice,
        BigDecimal lineTotal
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
        this.unitSalePrice = unitSalePrice;
        this.lineTotal = lineTotal;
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
    public void addRefundedQuantity(int qty) {
        if (qty <= 0 || this.refundedQuantity + qty > this.quantity) {
            throw new IllegalArgumentException("Invalid refund quantity: " + qty);
        }
        this.refundedQuantity += qty;
    }

    public int getQuantity() { return quantity; }
    public int getRefundedQuantity() { return refundedQuantity; }
    public BigDecimal getUnitSalePrice() { return unitSalePrice; }
    public BigDecimal getLineTotal() { return lineTotal; }
}
