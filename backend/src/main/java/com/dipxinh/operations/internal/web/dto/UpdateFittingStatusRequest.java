package com.dipxinh.operations.internal.web.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateFittingStatusRequest(
    @NotBlank(message = "Trạng thái lịch hẹn không được để trống")
    String status
) {}
