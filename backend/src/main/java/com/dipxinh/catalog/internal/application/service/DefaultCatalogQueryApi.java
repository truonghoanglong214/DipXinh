package com.dipxinh.catalog.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.catalog.internal.application.port.out.ProductRepository;
import com.dipxinh.catalog.internal.application.port.out.ProductVariantRepository;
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

    public DefaultCatalogQueryApi(ProductRepository productRepository, ProductVariantRepository variantRepository) {
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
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
