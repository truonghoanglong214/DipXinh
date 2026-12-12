package com.dipxinh.catalog.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateProductRequest(
    UUID categoryId,

    @NotBlank(message = "Mã SKU không được để trống")
    @Size(max = 80)
    String sku,

    @NotBlank(message = "Tên sản phẩm không được để trống")
    @Size(max = 220)
    String title,

    String description,
    boolean supportsRental,
    boolean supportsSale,
    boolean isPublished,
    String includedAccessories,
    String images,

    @Valid
    List<VariantRequest> variants
) {}
