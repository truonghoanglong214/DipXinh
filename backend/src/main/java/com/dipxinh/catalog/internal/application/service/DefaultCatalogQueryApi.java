package com.dipxinh.catalog.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.catalog.internal.application.port.out.CategoryRepository;
import com.dipxinh.catalog.internal.application.port.out.ProductRepository;
import com.dipxinh.catalog.internal.application.port.out.ProductVariantRepository;
import com.dipxinh.catalog.internal.domain.Category;
import com.dipxinh.catalog.internal.domain.Product;
import com.dipxinh.catalog.internal.domain.ProductVariant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class DefaultCatalogQueryApi implements CatalogQueryApi {

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final CategoryRepository categoryRepository;

    public DefaultCatalogQueryApi(
        ProductRepository productRepository,
        ProductVariantRepository variantRepository,
        CategoryRepository categoryRepository
    ) {
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean variantExistsInShop(UUID shopId, UUID variantId) {
        return variantRepository.findByShopIdAndId(shopId, variantId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VariantCatalogInfo> findVariant(UUID shopId, UUID variantId) {
        return variantRepository.findByShopIdAndId(shopId, variantId)
            .flatMap(variant -> productRepository.findByShopIdAndId(shopId, variant.productId())
                .map(product -> toInfo(product, variant)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<VariantCatalogInfo> findAllVariantsByShop(UUID shopId) {
        Map<UUID, Product> productsById = productRepository.findAllByShopId(shopId).stream()
            .collect(Collectors.toMap(Product::id, p -> p));

        return variantRepository.findAllByShopId(shopId).stream()
            .map(v -> {
                Product p = productsById.get(v.productId());
                return p != null ? toInfo(p, v) : null;
            })
            .filter(Objects::nonNull)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<VariantCatalogInfo> findPublishedVariantsByProduct(UUID shopId, UUID productId) {
        Optional<Product> productOpt = productRepository.findByShopIdAndId(shopId, productId)
            .filter(Product::isPublished);
        if (productOpt.isEmpty()) {
            return List.of();
        }
        Product product = productOpt.get();
        return variantRepository.findAllByShopIdAndProductId(shopId, productId).stream()
            .map(v -> toInfo(product, v))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublishedProductInfo> findPublishedProductsByShop(UUID shopId) {
        Map<UUID, String> categoryNames = categoryRepository.findAllByShopId(shopId).stream()
            .collect(Collectors.toMap(Category::id, Category::name, (a, b) -> a));
        Map<UUID, List<ProductVariant>> variantsByProduct = variantRepository.findAllByShopId(shopId).stream()
            .collect(Collectors.groupingBy(ProductVariant::productId));

        return productRepository.findAllByShopIdAndIsPublishedTrue(shopId).stream()
            .map(p -> {
                List<VariantCatalogInfo> variants = variantsByProduct.getOrDefault(p.id(), List.of()).stream()
                    .map(v -> toInfo(p, v))
                    .toList();
                return new PublishedProductInfo(
                    p.id(),
                    p.sku(),
                    p.title(),
                    p.description(),
                    p.categoryId() != null ? categoryNames.getOrDefault(p.categoryId(), "") : "",
                    p.supportsRental(),
                    p.supportsSale(),
                    p.includedAccessories(),
                    p.images(),
                    variants
                );
            })
            .toList();
    }

    private VariantCatalogInfo toInfo(Product p, ProductVariant v) {
        return new VariantCatalogInfo(
            v.id(),
            p.id(),
            p.sku(),
            p.title(),
            p.supportsRental(),
            p.supportsSale(),
            p.isPublished(),
            p.includedAccessories(),
            v.variantSku(),
            v.sizeLabel(),
            v.colorLabel(),
            v.rentalBasePrice(),
            v.rentalBaseDays(),
            v.rentalExtraDayPrice(),
            v.securityDepositAmount(),
            v.salePrice(),
            v.compareAtSalePrice()
        );
    }
}
