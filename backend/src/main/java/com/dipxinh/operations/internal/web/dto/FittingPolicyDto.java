package com.dipxinh.operations.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record FittingPolicyDto(
    @Min(value = 15, message = "Thời lượng ca thử tối thiểu 15 phút")
    @Max(value = 240, message = "Thời lượng ca thử tối đa 240 phút")
    int slotMinutes,

    @Min(value = 1, message = "Sức chứa mỗi ca tối thiểu 1 khách")
    @Max(value = 100, message = "Sức chứa mỗi ca tối đa 100 khách")
    int capacity,

    @Min(value = 0)
    @Max(value = 240)
    int bufferMinutes
) {}
