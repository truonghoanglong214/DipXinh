package com.dipxinh.catalog.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateProductRequest(
    UUID categoryId,

    @NotBlank(message = "Tên sản phẩm không được để trống")
    @Size(max = 220)
    String title,

    String description,
    boolean supportsRental,
    boolean supportsSale,
    boolean isPublished,
    String includedAccessories,
    String images
) {}
