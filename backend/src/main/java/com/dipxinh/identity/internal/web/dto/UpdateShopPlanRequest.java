package com.dipxinh.identity.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateShopPlanRequest(
    @NotBlank(message = "Mã gói dịch vụ không được để trống")
    @Size(max = 32, message = "Mã gói dịch vụ tối đa 32 ký tự")
    String planCode,

    @Size(max = 300, message = "Lý do tối đa 300 ký tự")
    String reason
) {}
