package com.dipxinh.operations.internal.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookFittingAppointmentRequest(
    @NotNull(message = "Thời gian bắt đầu lịch hẹn không được để trống")
    Instant startsAt,

    @NotBlank(message = "Họ và tên không được để trống")
    @Size(max = 160)
    String customerName,

    @NotBlank(message = "Số điện thoại không được để trống")
    @Size(max = 40)
    String customerPhone,

    @Email(message = "Email không hợp lệ")
    @Size(max = 320)
    String customerEmail,

    List<UUID> variantIds,

    @Size(max = 1000)
    String notes
) {}
