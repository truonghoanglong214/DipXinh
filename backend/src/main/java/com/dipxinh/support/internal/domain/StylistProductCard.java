package com.dipxinh.support.internal.domain;

public record StylistProductCard(
    String productId,
    String variantId,
    String title,
    String imageUrl,
    String sizeLabel,
    String colorLabel,
    String priceLabel,
    String availabilityLabel,
    String reason
) {}
