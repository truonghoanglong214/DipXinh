package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
    @Size(max = 500)
    String reason,
    Boolean refundAdvance,
    String refundMethod
) {}
