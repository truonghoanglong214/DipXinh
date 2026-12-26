package com.dipxinh.identity.api;

import java.util.List;
import java.util.UUID;

/**
 * Published when a shop's plan is changed to limits lower than current active usage.
 */
public record ShopPlanQuotaExceededEvent(
    UUID shopId,
    String planCode,
    List<String> warnings
) {}
