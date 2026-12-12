package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.Size;

public record ReportTransferRequest(
    @Size(max = 160)
    String transferProofRef
) {}
