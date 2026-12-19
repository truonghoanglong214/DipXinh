package com.dipxinh.catalog.internal.application.service;

import com.dipxinh.catalog.internal.application.port.out.CategoryRepository;
import com.dipxinh.catalog.internal.application.port.out.ProductRepository;
import com.dipxinh.catalog.internal.application.port.out.ProductVariantRepository;
import com.dipxinh.catalog.internal.domain.Product;
import com.dipxinh.catalog.internal.domain.ProductVariant;
import com.dipxinh.catalog.internal.infrastructure.entity.ProductEntity;
import com.dipxinh.catalog.internal.infrastructure.repository.SpringDataProductRepository;
import com.dipxinh.catalog.internal.web.dto.CreateProductRequest;
import com.dipxinh.catalog.internal.web.dto.ProductResponse;
import com.dipxinh.catalog.internal.web.dto.UpdateProductRequest;
import com.dipxinh.catalog.internal.web.dto.VariantRequest;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ProductService {

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final SpringDataProductRepository springDataProductRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public ProductService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        CategoryRepository categoryRepository,
        ProductRepository productRepository,
        ProductVariantRepository variantRepository,
        SpringDataProductRepository springDataProductRepository,
        JdbcTemplate jdbcTemplate,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.springDataProductRepository = springDataProductRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Transactional
    public ProductResponse createProduct(UUID shopId, UUID actorUserId, CreateProductRequest request) {
        tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (!request.supportsRental() && !request.supportsSale()) {
            throw new BusinessRuleException("INVALID_PRODUCT_MODE", "Sản phẩm phải hỗ trợ ít nhất Cho thuê hoặc Bán");
        }

        enforceProductLimit(shopId);
        validateCategory(shopId, request.categoryId());

        String sku = request.sku().trim();
        if (productRepository.existsByShopIdAndSku(shopId, sku)) {
            throw new ConflictException("PRODUCT_SKU_ALREADY_EXISTS", "Mã SKU " + sku + " đã tồn tại trong cửa hàng");
        }

        Product newProduct = new Product(
            null,
            shopId,
            request.categoryId(),
            sku,
            request.title().trim(),
            request.description(),
            request.supportsRental(),
            request.supportsSale(),
            request.isPublished(),
            normalizeJsonArray(request.includedAccessories()),
            normalizeJsonArray(request.images()),
            Instant.now(clock)
        );

        Product savedProduct = productRepository.save(newProduct);

        List<ProductVariant> savedVariants = Collections.emptyList();
        if (request.variants() != null && !request.variants().isEmpty()) {
            savedVariants = request.variants().stream()
                .map(v -> saveNewVariant(shopId, savedProduct.id(), v))
                .toList();
        }

        return toResponse(savedProduct, savedVariants);
    }

    @Transactional
    public ProductResponse updateProduct(UUID shopId, UUID productId, UUID actorUserId, UpdateProductRequest request) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (!request.supportsRental() && !request.supportsSale()) {
            throw new BusinessRuleException("INVALID_PRODUCT_MODE", "Sản phẩm phải hỗ trợ ít nhất Cho thuê hoặc Bán");
        }

        Product existing = productRepository.findByShopIdAndId(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));

        validateCategory(shopId, request.categoryId());

        Product updated = productRepository.save(new Product(
            existing.id(),
            existing.shopId(),
            request.categoryId(),
            existing.sku(),
            request.title().trim(),
            request.description(),
            request.supportsRental(),
            request.supportsSale(),
            request.isPublished(),
            request.includedAccessories() != null ? normalizeJsonArray(request.includedAccessories()) : existing.includedAccessories(),
            request.images() != null ? normalizeJsonArray(request.images()) : existing.images(),
            existing.createdAt()
        ));

        List<ProductVariant> variants = variantRepository.findAllByShopIdAndProductId(shopId, updated.id());
        return toResponse(updated, variants);
    }

    @Transactional
    public ProductResponse.VariantResponse addVariant(UUID shopId, UUID productId, UUID actorUserId, VariantRequest request) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        productRepository.findByShopIdAndId(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));

        ProductVariant saved = saveNewVariant(shopId, productId, request);
        return toVariantResponse(saved);
    }

    @Transactional
    public ProductResponse.VariantResponse updateVariant(
        UUID shopId,
        UUID productId,
        UUID variantId,
        UUID actorUserId,
        VariantRequest request
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        ProductVariant existing = variantRepository.findByShopIdAndId(shopId, variantId)
            .filter(v -> v.productId().equals(productId))
            .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm"));

        Product parentProduct = productRepository.findByShopIdAndId(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));
        validateVariantPricing(parentProduct, request);

        ProductVariant updated = variantRepository.save(new ProductVariant(
            existing.id(),
            existing.shopId(),
            existing.productId(),
            existing.variantSku(),
            request.sizeLabel(),
            request.colorLabel(),
            request.garmentMeasurements() != null ? request.garmentMeasurements() : existing.garmentMeasurements(),
            request.rentalBasePrice(),
            request.rentalBaseDays() != null ? request.rentalBaseDays() : existing.rentalBaseDays(),
            request.rentalExtraDayPrice(),
            request.securityDepositAmount() != null ? request.securityDepositAmount() : existing.securityDepositAmount(),
            request.salePrice(),
            request.compareAtSalePrice()
        ));

        return toVariantResponse(updated);
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> listProductsByShop(
        UUID shopId,
        UUID actorUserId,
        UUID categoryId,
        String search,
        Boolean publishedOnly
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);

        List<Product> products = Boolean.TRUE.equals(publishedOnly)
            ? productRepository.findAllByShopIdAndIsPublishedTrue(shopId)
            : productRepository.findAllByShopId(shopId);

        return filterAndMap(shopId, products, categoryId, null, search);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductByShop(UUID shopId, UUID productId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        Product product = productRepository.findByShopIdAndId(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));
        List<ProductVariant> variants = variantRepository.findAllByShopIdAndProductId(shopId, product.id());
        return toResponse(product, variants);
    }

    @Transactional
    public void archiveProduct(UUID shopId, UUID productId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        ProductEntity entity = springDataProductRepository.findByShopIdAndIdAndArchivedAtIsNull(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));

        Integer activeRentals = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM rental_order_items roi
            JOIN rental_orders ro ON ro.shop_id = roi.shop_id AND ro.id = roi.order_id
            JOIN product_variants pv ON pv.shop_id = roi.shop_id AND pv.id = roi.variant_id
            WHERE roi.shop_id = ?
              AND pv.product_id = ?
              AND ro.status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
            """,
            Integer.class,
            shopId,
            productId
        );
        Integer activeSales = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM sale_order_items soi
            JOIN sale_orders so ON so.shop_id = soi.shop_id AND so.id = soi.order_id
            JOIN product_variants pv ON pv.shop_id = soi.shop_id AND pv.id = soi.variant_id
            WHERE soi.shop_id = ?
              AND pv.product_id = ?
              AND so.status = 'PENDING_PAYMENT'
            """,
            Integer.class,
            shopId,
            productId
        );
        if ((activeRentals != null && activeRentals > 0) || (activeSales != null && activeSales > 0)) {
            throw new ConflictException(
                "PRODUCT_HAS_ACTIVE_ORDERS",
                "Không thể lưu trữ sản phẩm đang có đơn thuê hoặc đơn mua chờ xử lý"
            );
        }

        entity.archive(Instant.now(clock));
        springDataProductRepository.save(entity);
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> listPublishedProducts(UUID shopId, UUID categoryId, String mode, String search) {
        List<Product> products = productRepository.findAllByShopIdAndIsPublishedTrue(shopId);
        return filterAndMap(shopId, products, categoryId, mode, search);
    }

    @Transactional(readOnly = true)
    public ProductResponse getPublishedProduct(UUID shopId, UUID productId) {
        Product product = productRepository.findByShopIdAndId(shopId, productId)
            .filter(Product::isPublished)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));
        List<ProductVariant> variants = variantRepository.findAllByShopIdAndProductId(shopId, product.id());
        return toResponse(product, variants);
    }

    private ProductVariant saveNewVariant(UUID shopId, UUID productId, VariantRequest v) {
        Product parentProduct = productRepository.findByShopIdAndId(shopId, productId)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm"));
        validateVariantPricing(parentProduct, v);

        String variantSku = v.variantSku().trim();
        if (variantRepository.existsByShopIdAndVariantSku(shopId, variantSku)) {
            throw new ConflictException("VARIANT_SKU_ALREADY_EXISTS", "Mã biến thể " + variantSku + " đã tồn tại trong cửa hàng");
        }
        ProductVariant variant = new ProductVariant(
            null,
            shopId,
            productId,
            variantSku,
            v.sizeLabel(),
            v.colorLabel(),
            v.garmentMeasurements() != null && !v.garmentMeasurements().isBlank() ? v.garmentMeasurements() : "{}",
            v.rentalBasePrice(),
            v.rentalBaseDays() != null ? v.rentalBaseDays() : 1,
            v.rentalExtraDayPrice(),
            v.securityDepositAmount() != null ? v.securityDepositAmount() : BigDecimal.ZERO,
            v.salePrice(),
            v.compareAtSalePrice()
        );
        return variantRepository.save(variant);
    }

    private List<ProductResponse> filterAndMap(
        UUID shopId,
        List<Product> products,
        UUID categoryId,
        String mode,
        String search
    ) {
        String normalizedSearch = search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;
        String normalizedMode = mode != null && !mode.isBlank() ? mode.trim().toUpperCase(Locale.ROOT) : null;

        return products.stream()
            .filter(p -> categoryId == null || categoryId.equals(p.categoryId()))
            .filter(p -> {
                if ("RENTAL".equals(normalizedMode) || "RENT".equals(normalizedMode)) {
                    return p.supportsRental();
                }
                if ("SALE".equals(normalizedMode)) {
                    return p.supportsSale();
                }
                return true;
            })
            .filter(p -> normalizedSearch == null
                || p.title().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                || p.sku().toLowerCase(Locale.ROOT).contains(normalizedSearch))
            .map(p -> toResponse(p, variantRepository.findAllByShopIdAndProductId(shopId, p.id())))
            .toList();
    }

    private void validateCategory(UUID shopId, UUID categoryId) {
        if (categoryId != null && !categoryRepository.existsByShopIdAndId(shopId, categoryId)) {
            throw new ResourceNotFoundException("CATEGORY_NOT_FOUND", "Danh mục không tồn tại trong cửa hàng");
        }
    }

    private void validateVariantPricing(Product product, VariantRequest v) {
        if (product.supportsRental()) {
            if (v.rentalBasePrice() == null || v.rentalBasePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("INVALID_RENTAL_PRICE", "Sản phẩm cho thuê phải có giá thuê cơ bản lớn hơn 0");
            }
        }
        if (product.supportsSale()) {
            if (v.salePrice() == null || v.salePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("INVALID_SALE_PRICE", "Sản phẩm bán phải có giá bán lớn hơn 0");
            }
            if (v.compareAtSalePrice() != null && v.compareAtSalePrice().compareTo(v.salePrice()) < 0) {
                throw new BusinessRuleException("INVALID_COMPARE_PRICE", "Giá gốc so sánh phải lớn hơn hoặc bằng giá bán");
            }
        }
    }

    private void enforceProductLimit(UUID shopId) {
        shopDirectory.findProductLimit(shopId).ifPresent(limit -> {
            if (limit >= 0 && productRepository.countByShopId(shopId) >= limit) {
                throw new BusinessRuleException(
                    "PRODUCT_LIMIT_REACHED",
                    "Cửa hàng đã đạt giới hạn sản phẩm của gói hiện tại (" + limit + " sản phẩm)"
                );
            }
        });
    }

    private String normalizeJsonArray(String raw) {
        return raw != null && !raw.isBlank() ? raw.trim() : "[]";
    }

    private ProductResponse toResponse(Product product, List<ProductVariant> variants) {
        List<ProductResponse.VariantResponse> variantDtos = variants.stream()
            .map(this::toVariantResponse)
            .toList();

        return new ProductResponse(
            product.id(),
            product.shopId(),
            product.categoryId(),
            product.sku(),
            product.title(),
            product.description(),
            product.supportsRental(),
            product.supportsSale(),
            product.isPublished(),
            product.includedAccessories(),
            product.images(),
            product.createdAt(),
            variantDtos
        );
    }

    private ProductResponse.VariantResponse toVariantResponse(ProductVariant v) {
        return new ProductResponse.VariantResponse(
            v.id(),
            v.variantSku(),
            v.sizeLabel(),
            v.colorLabel(),
            v.garmentMeasurements(),
            v.rentalBasePrice(),
            v.rentalBaseDays(),
            v.rentalExtraDayPrice(),
            v.securityDepositAmount(),
            v.salePrice(),
            v.compareAtSalePrice()
        );
    }
}
