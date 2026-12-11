package com.dipxinh.catalog.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateCategoryRequest(
    UUID parentId,

    @NotBlank(message = "Tên danh mục không được để trống")
    @Size(max = 160, message = "Tên danh mục tối đa 160 ký tự")
    String name
) {}
