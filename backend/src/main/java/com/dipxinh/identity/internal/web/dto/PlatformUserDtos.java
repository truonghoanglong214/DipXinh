package com.dipxinh.identity.internal.web.dto;

import com.dipxinh.identity.internal.domain.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PlatformUserDtos {

    private PlatformUserDtos() {}

    public record PlatformUserResponse(
        UUID id,
        String email,
        String displayName,
        UserStatus status,
        boolean emailVerified,
        Instant emailVerifiedAt,
        long ownedShopCount,
        long activeSessionCount,
        boolean isPlatformAdmin,
        Instant createdAt
    ) {}

    public record UpdatePlatformUserStatusRequest(
        @NotNull(message = "Trạng thái không được để trống")
        UserStatus status,
        @NotBlank(message = "Vui lòng nhập lý do thao tác")
        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String reason
    ) {}

    public record PlatformLogoutAllRequest(
        @NotBlank(message = "Vui lòng nhập lý do thu hồi phiên đăng nhập")
        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String reason
    ) {}
}
