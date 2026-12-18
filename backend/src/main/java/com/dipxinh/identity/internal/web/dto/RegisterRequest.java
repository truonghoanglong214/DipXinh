package com.dipxinh.identity.internal.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @NotBlank(message = "Email can not be empty.")
    @Email(message = "Email is invalid.")
    @Size(max = 320, message = "Email can not exceed 320 characters.")
    String email,

    @NotBlank(message = "Password can not be empty.")
    @Size(min = 8, max = 100, message = "Mật khẩu phải từ 8 đến 100 ký tự.")
    String password,

    @NotBlank(message = "Display name can not be empty.")
    @Size(max = 150, message = "Display name can not exceed 150 characters.")
    String displayName,

    @Size(max = 256)
    String redirect
) {
    public RegisterRequest(String email, String password, String displayName) {
        this(email, password, displayName, null);
    }
}
