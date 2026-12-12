package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.Size;

public record ConfirmAdvanceRequest(
    String paymentMethod,

    @Size(max = 120)
    String externalReference
) {}
