package com.dipxinh.identity.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record ExtendSubscriptionRequest(
    @Min(value = 1, message = "Số tháng gia hạn tối thiểu là 1")
    @Max(value = 36, message = "Số tháng gia hạn tối đa là 36")
    Integer addMonths,

    Instant newEndsAt,

    String status,

    @NotBlank(message = "Vui lòng nhập lý do gia hạn")
    @Size(max = 500, message = "Lý do tối đa 500 ký tự")
    String reason
) {}
