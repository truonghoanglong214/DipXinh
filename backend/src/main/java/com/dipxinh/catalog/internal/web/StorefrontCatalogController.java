package com.dipxinh.catalog.internal.web;

import com.dipxinh.catalog.internal.application.service.CategoryService;
import com.dipxinh.catalog.internal.application.service.ProductService;
import com.dipxinh.catalog.internal.web.dto.CategoryResponse;
import com.dipxinh.catalog.internal.web.dto.ProductResponse;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}")
public class StorefrontCatalogController {

    private final ShopDirectory shopDirectory;
    private final CategoryService categoryService;
    private final ProductService productService;

    public StorefrontCatalogController(
        ShopDirectory shopDirectory,
        CategoryService categoryService,
        ProductService productService
    ) {
        this.shopDirectory = shopDirectory;
        this.categoryService = categoryService;
        this.productService = productService;
    }

    @GetMapping("/categories")
    public ResponseEntity<List<CategoryResponse>> listCategories(@PathVariable String slug) {
        var shop = requireStorefrontShop(slug);
        var response = categoryService.listPublicByShop(shop.id()).stream()
            .map(c -> new CategoryResponse(c.id(), c.shopId(), c.parentId(), c.name()))
            .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/products")
    public ResponseEntity<List<ProductResponse>> listProducts(
        @PathVariable String slug,
        @RequestParam(required = false) UUID categoryId,
        @RequestParam(required = false) String mode,
        @RequestParam(required = false) String search
    ) {
        var shop = requireStorefrontShop(slug);
        return ResponseEntity.ok(productService.listPublishedProducts(shop.id(), categoryId, mode, search));
    }

    @GetMapping("/products/{productId}")
    public ResponseEntity<ProductResponse> getProduct(
        @PathVariable String slug,
        @PathVariable UUID productId
    ) {
        var shop = requireStorefrontShop(slug);
        return ResponseEntity.ok(productService.getPublishedProduct(shop.id(), productId));
    }

    private ShopDirectory.PublicShopInfo requireStorefrontShop(String slug) {
        return shopDirectory.findActiveStorefrontBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }
}
