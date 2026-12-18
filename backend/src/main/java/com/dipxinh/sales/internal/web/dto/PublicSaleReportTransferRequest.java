package com.dipxinh.sales.internal.web.dto;

import jakarta.validation.constraints.Size;

public record PublicSaleReportTransferRequest(
    @Size(max = 40)
    String customerPhone,

    @Size(max = 128)
    String trackingToken,

    @Size(max = 160)
    String transferProofRef
) {}
