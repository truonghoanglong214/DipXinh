package com.dipxinh.inventory.internal.web.dto;

import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record UpdateRentalUnitConditionRequest(
    @NotNull RentalUnitCondition physicalCondition,
    Instant actualReadyAt
) {}
