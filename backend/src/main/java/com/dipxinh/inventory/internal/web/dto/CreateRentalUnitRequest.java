package com.dipxinh.inventory.internal.web.dto;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateRentalUnitRequest(
    @NotNull UUID variantId,
    @Min(1) @Max(50) int count,
    @Size(max = 80) String unitCodePrefix,
    RentalUnitCondition initialCondition
) {}
