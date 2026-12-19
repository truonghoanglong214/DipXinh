package com.dipxinh.booking.internal.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateCustomerRequest(
    @NotBlank(message = "Tên khách hàng không được để trống")
    @Size(max = 160)
    String contactName,

    @NotBlank(message = "Số điện thoại không được để trống")
    @Size(max = 40)
    String contactPhone,

    @Email(message = "Email không hợp lệ")
    @Size(max = 320)
    String contactEmail,

    String measurements,
    String crmNotes,
    String riskFlag
) {}
