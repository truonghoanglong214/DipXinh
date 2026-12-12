package com.dipxinh.identity.internal.domain;

import java.util.UUID;

public record ShopRole(
    UUID id,
    UUID shopId,
    String code,
    String displayName
) {
}
