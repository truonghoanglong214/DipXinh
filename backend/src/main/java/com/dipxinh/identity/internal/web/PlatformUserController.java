package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.PlatformUserService;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.PlatformUserDtos.PlatformLogoutAllRequest;
import com.dipxinh.identity.internal.web.dto.PlatformUserDtos.PlatformUserResponse;
import com.dipxinh.identity.internal.web.dto.PlatformUserDtos.UpdatePlatformUserStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/platform/users")
public class PlatformUserController {

    private final PlatformUserService platformUserService;

    public PlatformUserController(PlatformUserService platformUserService) {
        this.platformUserService = platformUserService;
    }

    @GetMapping
    public ResponseEntity<List<PlatformUserResponse>> listUsers(
        @RequestParam(required = false) String query,
        @RequestParam(defaultValue = "ALL") String status,
        @RequestParam(defaultValue = "50") int limit,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var users = platformUserService.listUsers(principal.userId(), query, status, limit).stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(users);
    }

    @PostMapping("/{userId}/verify-email")
    public ResponseEntity<PlatformUserResponse> verifyEmail(
        @PathVariable UUID userId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(toResponse(platformUserService.verifyEmailManually(userId, principal.userId())));
    }

    @PostMapping("/{userId}/status")
    public ResponseEntity<PlatformUserResponse> updateUserStatus(
        @PathVariable UUID userId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdatePlatformUserStatusRequest request
    ) {
        var updated = platformUserService.updateUserStatus(
            userId,
            principal.userId(),
            request.status(),
            request.reason()
        );
        return ResponseEntity.ok(toResponse(updated));
    }

    @PostMapping("/{userId}/logout-all")
    public ResponseEntity<Void> revokeAllSessions(
        @PathVariable UUID userId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody PlatformLogoutAllRequest request
    ) {
        platformUserService.revokeAllUserSessions(userId, principal.userId(), request.reason());
        return ResponseEntity.noContent().build();
    }

    private PlatformUserResponse toResponse(PlatformUserService.PlatformUserSummary s) {
        return new PlatformUserResponse(
            s.id(),
            s.email(),
            s.displayName(),
            s.status(),
            s.emailVerified(),
            s.emailVerifiedAt(),
            s.ownedShopCount(),
            s.activeSessionCount(),
            s.isPlatformAdmin(),
            s.createdAt()
        );
    }
}
