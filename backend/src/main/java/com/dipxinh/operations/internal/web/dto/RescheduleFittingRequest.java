package com.dipxinh.operations.internal.web.dto;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record RescheduleFittingRequest(
    @NotNull(message = "Vui lòng chọn khung giờ hẹn mới")
    Instant startsAt
) {}
