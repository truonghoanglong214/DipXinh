package com.dipxinh.catalog.internal.web;

import com.dipxinh.catalog.internal.application.service.ProductService;
import com.dipxinh.catalog.internal.web.dto.CreateProductRequest;
import com.dipxinh.catalog.internal.web.dto.ProductResponse;
import com.dipxinh.catalog.internal.web.dto.UpdateProductRequest;
import com.dipxinh.catalog.internal.web.dto.VariantRequest;
import com.dipxinh.identity.api.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public ResponseEntity<List<ProductResponse>> list(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) UUID categoryId,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) Boolean publishedOnly
    ) {
        return ResponseEntity.ok(
            productService.listProductsByShop(shopId, principal.userId(), categoryId, search, publishedOnly)
        );
    }

    @GetMapping("/{productId}")
    public ResponseEntity<ProductResponse> getOne(
        @PathVariable UUID shopId,
        @PathVariable UUID productId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(productService.getProductByShop(shopId, productId, principal.userId()));
    }

    @PostMapping
    public ResponseEntity<ProductResponse> create(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody CreateProductRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(productService.createProduct(shopId, principal.userId(), request));
    }

    @PutMapping("/{productId}")
    public ResponseEntity<ProductResponse> update(
        @PathVariable UUID shopId,
        @PathVariable UUID productId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody UpdateProductRequest request
    ) {
        return ResponseEntity.ok(productService.updateProduct(shopId, productId, principal.userId(), request));
    }

    @PostMapping("/{productId}/variants")
    public ResponseEntity<ProductResponse.VariantResponse> addVariant(
        @PathVariable UUID shopId,
        @PathVariable UUID productId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody VariantRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(productService.addVariant(shopId, productId, principal.userId(), request));
    }

    @PutMapping("/{productId}/variants/{variantId}")
    public ResponseEntity<ProductResponse.VariantResponse> updateVariant(
        @PathVariable UUID shopId,
        @PathVariable UUID productId,
        @PathVariable UUID variantId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody VariantRequest request
    ) {
        return ResponseEntity.ok(
            productService.updateVariant(shopId, productId, variantId, principal.userId(), request)
        );
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> archive(
        @PathVariable UUID shopId,
        @PathVariable UUID productId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        productService.archiveProduct(shopId, productId, principal.userId());
        return ResponseEntity.noContent().build();
    }
}
