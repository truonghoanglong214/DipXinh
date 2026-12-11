package com.dipxinh.catalog.internal.web.dto;

public record MediaUploadResponse(
    String url,
    String contentType,
    long size
) {}
