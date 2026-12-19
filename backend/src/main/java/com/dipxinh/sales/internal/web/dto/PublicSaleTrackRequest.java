package com.dipxinh.sales.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PublicSaleTrackRequest(
    @NotBlank(message = "Mã đơn không được để trống")
    @Size(max = 60)
    String publicCode,

    @Size(max = 40)
    String customerPhone,

    @Size(max = 128)
    String trackingToken
) {}
