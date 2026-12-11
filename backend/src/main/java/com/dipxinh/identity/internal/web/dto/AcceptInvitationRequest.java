package com.dipxinh.identity.internal.web.dto;

import jakarta.validation.constraints.NotBlank;

public record AcceptInvitationRequest(
    @NotBlank(message = "Mã lời mời không được để trống")
    String token
) {}
