package com.dipxinh.catalog.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public read-only catalog query contract exposed by the catalog module
 * for inventory, booking, sales, and operations modules.
 */
public interface CatalogQueryApi {

    record VariantCatalogInfo(
        UUID variantId,
        UUID productId,
        String productSku,
        String productTitle,
        boolean supportsRental,
        boolean supportsSale,
        boolean isPublished,
        String includedAccessories,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal securityDepositAmount,
        BigDecimal salePrice,
        BigDecimal compareAtSalePrice
    ) {}

    record PublishedProductInfo(
        UUID productId,
        String sku,
        String title,
        String description,
        String categoryName,
        boolean supportsRental,
        boolean supportsSale,
        String includedAccessories,
        String images,
        List<VariantCatalogInfo> variants
    ) {}

    boolean variantExistsInShop(UUID shopId, UUID variantId);

    Optional<VariantCatalogInfo> findVariant(UUID shopId, UUID variantId);

    List<VariantCatalogInfo> findAllVariantsByShop(UUID shopId);

    List<VariantCatalogInfo> findPublishedVariantsByProduct(UUID shopId, UUID productId);

    List<PublishedProductInfo> findPublishedProductsByShop(UUID shopId);
}
