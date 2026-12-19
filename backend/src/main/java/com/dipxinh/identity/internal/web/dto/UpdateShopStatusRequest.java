package com.dipxinh.identity.internal.web.dto;

import com.dipxinh.identity.internal.domain.ShopStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateShopStatusRequest(
    @NotNull(message = "Trạng thái không được để trống")
    ShopStatus status,
    String reason
) {}
