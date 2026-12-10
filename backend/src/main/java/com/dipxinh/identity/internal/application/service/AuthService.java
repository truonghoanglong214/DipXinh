package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.internal.application.dto.LoginResult;
import com.dipxinh.identity.internal.application.exception.EmailAlreadyExistsException;
import com.dipxinh.identity.internal.application.exception.InvalidCredentialsException;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.AuthRefreshTokenRepository;
import com.dipxinh.identity.internal.application.port.out.AuthSessionRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.AuthRefreshToken;
import com.dipxinh.identity.internal.domain.AuthSession;
import com.dipxinh.identity.internal.domain.UserStatus;
import com.dipxinh.identity.internal.security.JwtTokenService;
import com.dipxinh.identity.internal.security.TokenHashUtils;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final AuthSessionRepository authSessionRepository;
    private final AuthRefreshTokenRepository authRefreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final Clock clock;
    private final long idleDays;
    private final long absoluteDays;
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private record PasswordResetEntry(UUID userId, Instant expiresAt) {}
    private final Map<String, PasswordResetEntry> passwordResetTokens = new ConcurrentHashMap<>();

    public AuthService(
        AppUserRepository appUserRepository,
        AuthSessionRepository authSessionRepository,
        AuthRefreshTokenRepository authRefreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtTokenService jwtTokenService,
        Clock clock,
        @Value("${app.security.session.idle-days:7}") long idleDays,
        @Value("${app.security.session.absolute-days:30}") long absoluteDays
    ) {
        this.appUserRepository = appUserRepository;
        this.authSessionRepository = authSessionRepository;
        this.authRefreshTokenRepository = authRefreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.clock = clock;
        this.idleDays = idleDays;
        this.absoluteDays = absoluteDays;
    }

    public AppUser authenticate(String email, String rawPassword) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            throw new InvalidCredentialsException();
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AppUser existedUser = appUserRepository.findByEmail(normalizedEmail)
            .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(rawPassword, existedUser.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        if (!existedUser.canLogin()) {
            throw new InvalidCredentialsException();
        }

        return existedUser;
    }

    @Transactional
    public AppUser register(String email, String rawPassword, String displayName)
    {
        if(email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank())
        {
            throw new InvalidCredentialsException();
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if(appUserRepository.existsByEmail(normalizedEmail))
        {
            throw new EmailAlreadyExistsException("Email has been used.");
        }

        String passwordHash = passwordEncoder.encode(rawPassword);
        AppUser user = new AppUser(
            null,
            normalizedEmail,
            passwordHash,
            displayName,
            UserStatus.ACTIVE
        );

        return appUserRepository.save(user);
    }

    @Transactional
    public LoginResult login(String email, String rawPassword, String clientLabel) {
        AppUser user = authenticate(email, rawPassword);
        Instant now = Instant.now(clock);
        Instant absoluteExpiry = now.plus(absoluteDays, ChronoUnit.DAYS);
        Instant refreshExpiry = now.plus(idleDays, ChronoUnit.DAYS);

        AuthSession newSession = new AuthSession(
            null,
            user.getId(),
            clientLabel != null && !clientLabel.isBlank() ? clientLabel : "Unknown Client",
            now,
            now,
            absoluteExpiry,
            null,
            null
        );
        AuthSession savedSession = authSessionRepository.save(newSession);

        String rawRefreshToken = TokenHashUtils.generateRandomOpaqueToken();
        String tokenHash = TokenHashUtils.hashSha256(rawRefreshToken);

        AuthRefreshToken refreshToken = new AuthRefreshToken(
            null,
            savedSession.id(),
            tokenHash,
            null,
            now,
            refreshExpiry,
            null,
            null,
            null
        );
        authRefreshTokenRepository.save(refreshToken);

        String accessToken = jwtTokenService.generateAccessToken(
            user.getId(),
            savedSession.id(),
            user.getEmail()
        );

        return new LoginResult(user, savedSession, accessToken, rawRefreshToken, refreshExpiry);
    }

    public AppUser getProfile(UUID userId) {
        return appUserRepository.findById(userId)
            .orElseThrow(InvalidCredentialsException::new);
    }

    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public LoginResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidCredentialsException();
        }

        String tokenHash = TokenHashUtils.hashSha256(rawRefreshToken);
        AuthRefreshToken oldToken = authRefreshTokenRepository.findByTokenHash(tokenHash)
            .orElseThrow(InvalidCredentialsException::new);

        AuthSession session = authSessionRepository.findById(oldToken.sessionId())
            .orElseThrow(InvalidCredentialsException::new);

        Instant now = Instant.now(clock);

        // 1. PHÁT HIỆN REPLAY ATTACK (Token đã dùng hoặc đã bị thu hồi)
        if (oldToken.usedAt() != null || oldToken.revokedAt() != null || !session.isActive(now)) {
            // Đánh dấu token bị tái sử dụng
            AuthRefreshToken reuseToken = new AuthRefreshToken(
                oldToken.id(),
                oldToken.sessionId(),
                oldToken.tokenHash(),
                oldToken.parentTokenId(),
                oldToken.createdAt(),
                oldToken.expiresAt(),
                oldToken.usedAt(),
                now,
                now
            );
            authRefreshTokenRepository.save(reuseToken);

            // Thu hồi toàn bộ session và tất cả token của session này
            AuthSession revokedSession = new AuthSession(
                session.id(),
                session.userId(),
                session.clientLabel(),
                session.createdAt(),
                session.lastUsedAt(),
                session.absoluteExpiresAt(),
                now,
                "REUSE_DETECTED"
            );
            authSessionRepository.save(revokedSession);
            authRefreshTokenRepository.revokeAllBySessionId(session.id(), now);

            throw new InvalidCredentialsException();
        }

        // Kiểm tra hạn sử dụng của refresh token
        if (now.isAfter(oldToken.expiresAt())) {
            throw new InvalidCredentialsException();
        }

        // 2. TOKEN HỢP LỆ: Đánh dấu token cũ là ĐÃ DÙNG
        AuthRefreshToken usedOldToken = new AuthRefreshToken(
            oldToken.id(),
            oldToken.sessionId(),
            oldToken.tokenHash(),
            oldToken.parentTokenId(),
            oldToken.createdAt(),
            oldToken.expiresAt(),
            now,
            null,
            null
        );
        authRefreshTokenRepository.save(usedOldToken);

        // 3. Cập nhật lastUsedAt cho Session
        AuthSession updatedSession = new AuthSession(
            session.id(),
            session.userId(),
            session.clientLabel(),
            session.createdAt(),
            now,
            session.absoluteExpiresAt(),
            null,
            null
        );
        authSessionRepository.save(updatedSession);

        // 4. Sinh Refresh Token mới (không vượt quá absoluteExpiresAt của session)
        Instant newRefreshExpiry = now.plus(idleDays, ChronoUnit.DAYS);
        if (newRefreshExpiry.isAfter(session.absoluteExpiresAt())) {
            newRefreshExpiry = session.absoluteExpiresAt();
        }

        String newRawRefreshToken = TokenHashUtils.generateRandomOpaqueToken();
        String newTokenHash = TokenHashUtils.hashSha256(newRawRefreshToken);

        AuthRefreshToken newRefreshToken = new AuthRefreshToken(
            null,
            session.id(),
            newTokenHash,
            oldToken.id(),
            now,
            newRefreshExpiry,
            null,
            null,
            null
        );
        authRefreshTokenRepository.save(newRefreshToken);

        // 5. Cấp Access Token mới
        AppUser user = appUserRepository.findById(session.userId())
            .orElseThrow(InvalidCredentialsException::new);

        String newAccessToken = jwtTokenService.generateAccessToken(
            user.getId(),
            session.id(),
            user.getEmail()
        );

        return new LoginResult(user, updatedSession, newAccessToken, newRawRefreshToken, newRefreshExpiry);
    }

    @Transactional
    public void logout(UUID sessionId) {
        Instant now = Instant.now(clock);
        authSessionRepository.findById(sessionId).ifPresent(session -> {
            AuthSession revokedSession = new AuthSession(
                session.id(),
                session.userId(),
                session.clientLabel(),
                session.createdAt(),
                session.lastUsedAt(),
                session.absoluteExpiresAt(),
                now,
                "USER_LOGOUT"
            );
            authSessionRepository.save(revokedSession);
            authRefreshTokenRepository.revokeAllBySessionId(sessionId, now);
        });
    }

    @Transactional
    public void logoutByRefreshToken(String rawRefreshToken)
    {
        if(rawRefreshToken == null || rawRefreshToken.isBlank())
        {
            return;
        }

        String tokenHash = TokenHashUtils.hashSha256(rawRefreshToken);
        authRefreshTokenRepository.findByTokenHash(tokenHash)
            .ifPresent(token -> logout(token.sessionId()));
    }

    @Transactional(readOnly = true)
    public List<AuthSession> listActiveSessions(UUID userId) {
        return authSessionRepository.findActiveByUserId(userId,
            Instant.now(clock));
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId) {
        AuthSession session = authSessionRepository.findById(sessionId)
            .filter(s -> s.userId().equals(userId))
            .orElseThrow(() -> new ResourceNotFoundException("SESSION_NOT_FOUND",
                "Session not found."));

        if (session.revokedAt() != null) {
            return;
        }

        Instant now = Instant.now(clock);
        AuthSession revokedSession = new AuthSession(
            session.id(),
            session.userId(),
            session.clientLabel(),
            session.createdAt(),
            session.lastUsedAt(),
            session.absoluteExpiresAt(),
            now,
            "USER_REVOKE_SESSION"
        );
        authSessionRepository.save(revokedSession);
        authRefreshTokenRepository.revokeAllBySessionId(sessionId, now);
    }

    @Transactional
    public void logoutAll(UUID userId) {
        Instant now = Instant.now(clock);
        authSessionRepository.revokeAllByUserId(userId, now, "USER_LOGOUT_ALL");
        authRefreshTokenRepository.revokeAllByUserId(userId, now);
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String
        newPassword) {
        AppUser user = appUserRepository.findById(userId)
            .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessRuleException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }

        String newHash = passwordEncoder.encode(newPassword);
        AppUser updatedUser = new AppUser(
            user.getId(),
            user.getEmail(),
            newHash,
            user.getDisplayName(),
            user.getStatus()
        );
        appUserRepository.save(updatedUser);

        Instant now = Instant.now(clock);
        authSessionRepository.revokeAllByUserId(userId, now, "PASSWORD_CHANGED");
        authRefreshTokenRepository.revokeAllByUserId(userId, now);
    }

    public void requestPasswordReset(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        appUserRepository.findByEmail(normalizedEmail).ifPresent(user -> {
            if (!user.canLogin()) {
                return;
            }
            String rawToken = TokenHashUtils.generateRandomOpaqueToken();
            String tokenHash = TokenHashUtils.hashSha256(rawToken);
            Instant expiresAt = Instant.now(clock).plus(15, ChronoUnit.MINUTES);
            passwordResetTokens.put(tokenHash, new PasswordResetEntry(user.getId(),
                expiresAt));

            log.info("[DEV PASSWORD RESET] email={} token={} expiresAt={}",
                normalizedEmail, rawToken, expiresAt);
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired.");
        }

        String tokenHash = TokenHashUtils.hashSha256(rawToken);
        PasswordResetEntry entry = passwordResetTokens.remove(tokenHash);
        Instant now = Instant.now(clock);

        if (entry == null || now.isAfter(entry.expiresAt())) {
            throw new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired.");
        }

        AppUser user = appUserRepository.findById(entry.userId())
            .orElseThrow(() -> new BusinessRuleException("INVALID_RESET_TOKEN",
                "Password reset token is invalid or expired."));

        String newHash = passwordEncoder.encode(newPassword);
        AppUser updatedUser = new AppUser(
            user.getId(),
            user.getEmail(),
            newHash,
            user.getDisplayName(),
            user.getStatus()
        );
        appUserRepository.save(updatedUser);

        authSessionRepository.revokeAllByUserId(user.getId(), now,
            "PASSWORD_RESET");
        authRefreshTokenRepository.revokeAllByUserId(user.getId(), now);
    }
}
