package com.dipxinh.identity.internal.web.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PlatformPlanResponse(
    UUID id,
    String code,
    String name,
    int staffLimit,
    int productLimit,
    BigDecimal pricePerMonth,
    boolean isActive
) {}
