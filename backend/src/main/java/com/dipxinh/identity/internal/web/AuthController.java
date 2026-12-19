package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.dto.LoginResult;
import com.dipxinh.identity.internal.application.exception.InvalidCredentialsException;
import com.dipxinh.identity.internal.application.service.AuthService;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.*;
import com.dipxinh.shared.exception.ForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final boolean cookieSecure;
    private final boolean requireOrigin;
    private final List<String> allowedOrigins;
    private final Clock clock;

    public AuthController(
        AuthService authService,
        @Value("${app.security.cookie.secure:false}") boolean cookieSecure,
        @Value("${app.security.csrf.require-origin:false}") boolean requireOrigin,
        @Value("${app.security.cors.allowed-origins}") List<String> allowedOrigins,
        Clock clock
    ) {
        this.authService = authService;
        this.cookieSecure = cookieSecure;
        this.requireOrigin = requireOrigin;
        this.allowedOrigins = allowedOrigins;
        this.clock = clock;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
        @Valid @RequestBody LoginRequest request,
        @RequestHeader(value = "User-Agent", defaultValue = "Browser") String userAgent,
        HttpServletRequest httpRequest
    ) {
        LoginResult result = authService.login(request.email(), request.password(), userAgent, httpRequest.getRemoteAddr());

        long maxAgeSeconds = Math.max(0, Duration.between(Instant.now(clock), result.refreshTokenExpiresAt()).toSeconds());
        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", result.rawRefreshToken())
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/v1/auth")
            .sameSite("Lax")
            .maxAge(maxAgeSeconds)
            .build();

        LoginResponse responseBody = new LoginResponse(
            result.accessToken(),
            new UserProfileResponse(
                result.user().getId(),
                result.user().getEmail(),
                result.user().getDisplayName(),
                authService.isPlatformAdmin(result.user().getEmail()),
                result.user().isEmailVerified()
            )
        );

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
            .body(responseBody);
    }

    @PostMapping("/register")
    public  ResponseEntity<UserProfileResponse> register(
        @Valid
        @RequestBody
        RegisterRequest request,
        HttpServletRequest httpRequest)
    {
        var user = authService.register(request.email(), request.password(), request.displayName(), request.redirect(), httpRequest.getRemoteAddr());
        UserProfileResponse response = new UserProfileResponse(
            user.getId(),
            user.getEmail(),
            user.getDisplayName(),
            authService.isPlatformAdmin(user.getEmail()),
            user.isEmailVerified()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Void> verifyEmail(
        @Valid @RequestBody VerifyEmailRequest request
    ) {
        authService.verifyEmail(request.token());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(
        @Valid @RequestBody ResendVerificationRequest request
    ) {
        authService.resendVerification(request.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
        @CookieValue(name = "refreshToken", required = false) String rawRefreshToken,
        @RequestHeader(value = "Origin", required = false) String origin
    ) {
        validateOriginIfRequired(origin);
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidCredentialsException();
        }

        LoginResult result = authService.refresh(rawRefreshToken);

        long maxAgeSeconds = Math.max(0, Duration.between(Instant.now(clock), result.refreshTokenExpiresAt()).toSeconds());
        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", result.rawRefreshToken())
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/v1/auth")
            .sameSite("Lax")
            .maxAge(maxAgeSeconds)
            .build();

        LoginResponse responseBody = new LoginResponse(
            result.accessToken(),
            new UserProfileResponse(
                result.user().getId(),
                result.user().getEmail(),
                result.user().getDisplayName(),
                authService.isPlatformAdmin(result.user().getEmail()),
                result.user().isEmailVerified()
            )
        );

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
            .body(responseBody);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
        @org.springframework.security.core.annotation.AuthenticationPrincipal com.dipxinh.identity.internal.security.UserPrincipal principal,
        @CookieValue(name = "refreshToken", required = false) String rawRefreshToken,
        @RequestHeader(value = "Origin", required = false) String origin
    ) {
        validateOriginIfRequired(origin);
        if (principal != null) {
            authService.logout(principal.sessionId());
        }
        else if(rawRefreshToken != null && !rawRefreshToken.isBlank())
        {
            authService.logoutByRefreshToken(rawRefreshToken);
        }

        ResponseCookie deleteCookie = ResponseCookie.from("refreshToken", "")
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/v1/auth")
            .sameSite("Lax")
            .maxAge(0)
            .build();

        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, deleteCookie.toString())
            .build();
    }
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        authService.logoutAll(principal.userId());
        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, buildDeleteRefreshCookie().toString())
            .build();
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<SessionItemResponse>> listSessions(
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        List<SessionItemResponse> sessions =
            authService.listActiveSessions(principal.userId())
                .stream()
                .map(s -> new SessionItemResponse(
                    s.id(),
                    s.clientLabel(),
                    s.createdAt(),
                    s.lastUsedAt(),
                    s.absoluteExpiresAt(),
                    s.id().equals(principal.sessionId())
                ))
                .toList();
        return ResponseEntity.ok(sessions);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> revokeSession(
        @AuthenticationPrincipal UserPrincipal principal,
        @PathVariable UUID sessionId
    ) {
        authService.revokeSession(principal.userId(), sessionId);
        if (sessionId.equals(principal.sessionId())) {
            return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildDeleteRefreshCookie().toString())
                .build();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody ChangePasswordRequest request
    ) {
        authService.changePassword(principal.userId(), request.currentPassword(),
            request.newPassword());
        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, buildDeleteRefreshCookie().toString())
            .build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(
        @Valid @RequestBody ForgotPasswordRequest request,
        HttpServletRequest httpRequest
    ) {
        authService.requestPasswordReset(request.email(), httpRequest.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
        @Valid @RequestBody ResetPasswordRequest request
    ) {
        authService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    private void validateOriginIfRequired(String origin) {
        if (!requireOrigin) {
            return;
        }
        if (origin == null || origin.isBlank() || !allowedOrigins.contains(origin))
        {
            throw new ForbiddenException("INVALID_ORIGIN", "Request origin is not allowed.");
        }
    }

    private ResponseCookie buildDeleteRefreshCookie() {
        return ResponseCookie.from("refreshToken", "")
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/v1/auth")
            .sameSite("Lax")
            .maxAge(0)
            .build();
    }
}


