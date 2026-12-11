package com.dipxinh.catalog.internal.web.dto;

import java.util.UUID;

public record CategoryResponse(
    UUID id,
    UUID shopId,
    UUID parentId,
    String name
) {}
