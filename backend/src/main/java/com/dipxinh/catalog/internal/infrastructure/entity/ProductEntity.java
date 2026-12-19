package com.dipxinh.catalog.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "products",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_products_shop_id", columnNames = {"shop_id", "id"}),
        @UniqueConstraint(name = "uk_products_shop_sku", columnNames = {"shop_id", "sku"})
    }
)
public class ProductEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "sku", nullable = false, length = 80)
    private String sku;

    @Column(name = "title", nullable = false, length = 220)
    private String title;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "supports_rental", nullable = false)
    private boolean supportsRental = true;

    @Column(name = "supports_sale", nullable = false)
    private boolean supportsSale = false;

    @Column(name = "is_published", nullable = false)
    private boolean isPublished = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "included_accessories", nullable = false, columnDefinition = "jsonb")
    private String includedAccessories = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "images", nullable = false, columnDefinition = "jsonb")
    private String images = "[]";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "archived_at")
    private Instant archivedAt;

    protected ProductEntity() {}

    public ProductEntity(
        UUID shopId,
        UUID categoryId,
        String sku,
        String title,
        String description,
        boolean supportsRental,
        boolean supportsSale,
        boolean isPublished,
        String includedAccessories,
        String images,
        Instant createdAt
    ) {
        this.shopId = shopId;
        this.categoryId = categoryId;
        this.sku = sku;
        this.title = title;
        this.description = description;
        this.supportsRental = supportsRental;
        this.supportsSale = supportsSale;
        this.isPublished = isPublished;
        this.includedAccessories = includedAccessories != null ? includedAccessories : "[]";
        this.images = images != null ? images : "[]";
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public void update(
        UUID categoryId,
        String title,
        String description,
        boolean supportsRental,
        boolean supportsSale,
        boolean isPublished,
        String includedAccessories,
        String images
    ) {
        this.categoryId = categoryId;
        this.title = title;
        this.description = description;
        this.supportsRental = supportsRental;
        this.supportsSale = supportsSale;
        this.isPublished = isPublished;
        if (includedAccessories != null) {
            this.includedAccessories = includedAccessories;
        }
        if (images != null) {
            this.images = images;
        }
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getCategoryId() { return categoryId; }
    public String getSku() { return sku; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public boolean isSupportsRental() { return supportsRental; }
    public boolean isSupportsSale() { return supportsSale; }
    public boolean isPublished() { return isPublished; }
    public String getIncludedAccessories() { return includedAccessories; }
    public String getImages() { return images; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getArchivedAt() { return archivedAt; }
    public void archive(Instant archivedAt) {
        this.archivedAt = archivedAt;
        this.isPublished = false;
    }
}
