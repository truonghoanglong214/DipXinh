package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.Size;

public record PublicCancelOrderRequest(
    @Size(max = 40)
    String customerPhone,

    @Size(max = 128)
    String trackingToken,

    @Size(max = 500)
    String reason
) {}
