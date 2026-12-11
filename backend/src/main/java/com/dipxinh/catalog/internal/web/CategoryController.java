package com.dipxinh.catalog.internal.web;

import com.dipxinh.catalog.internal.application.service.CategoryService;
import com.dipxinh.catalog.internal.domain.Category;
import com.dipxinh.catalog.internal.web.dto.CategoryResponse;
import com.dipxinh.catalog.internal.web.dto.CreateCategoryRequest;
import com.dipxinh.identity.api.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public ResponseEntity<List<CategoryResponse>> list(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var response = categoryService.listByShop(shopId, principal.userId()).stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> create(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody CreateCategoryRequest request
    ) {
        Category created = categoryService.create(shopId, principal.userId(), request.parentId(), request.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(created));
    }

    @PutMapping("/{categoryId}")
    public ResponseEntity<CategoryResponse> update(
        @PathVariable UUID shopId,
        @PathVariable UUID categoryId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody CreateCategoryRequest request
    ) {
        Category updated = categoryService.update(shopId, categoryId, principal.userId(), request.parentId(), request.name());
        return ResponseEntity.ok(toResponse(updated));
    }

    @DeleteMapping("/{categoryId}")
    public ResponseEntity<Void> delete(
        @PathVariable UUID shopId,
        @PathVariable UUID categoryId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        categoryService.delete(shopId, categoryId, principal.userId());
        return ResponseEntity.noContent().build();
    }

    private CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.id(), c.shopId(), c.parentId(), c.name());
    }
}
