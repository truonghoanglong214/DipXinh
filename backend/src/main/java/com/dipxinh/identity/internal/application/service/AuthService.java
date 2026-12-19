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
import com.dipxinh.identity.internal.infrastructure.entity.UserActionTokenEntity;
import com.dipxinh.identity.internal.infrastructure.repository.SpringDataUserActionTokenRepository;
import com.dipxinh.identity.internal.security.JwtTokenService;
import com.dipxinh.identity.internal.security.TokenHashUtils;
import com.dipxinh.shared.event.EmailOutboxRequestEvent;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private static final int MAX_CLIENT_LABEL_LENGTH = 120;
    private static final String TOKEN_TYPE_EMAIL_VERIFY = "EMAIL_VERIFY";
    private static final String TOKEN_TYPE_PASSWORD_RESET = "PASSWORD_RESET";
    private static final long EMAIL_VERIFY_TTL_HOURS = 24L;
    private static final long PASSWORD_RESET_TTL_MINUTES = 15L;
    private static final long RESEND_COOLDOWN_SECONDS = 60L;

    private final AppUserRepository appUserRepository;
    private final AuthSessionRepository authSessionRepository;
    private final AuthRefreshTokenRepository authRefreshTokenRepository;
    private final SpringDataUserActionTokenRepository actionTokenRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final Clock clock;
    private final long idleDays;
    private final long absoluteDays;
    private final Set<String> platformAdminEmails;
    private final String publicUrl;
    private final boolean requireEmailVerification;
    private final SlidingWindowIpRateLimiter passwordResetEmailCooldown =
        new SlidingWindowIpRateLimiter(1, Duration.ofSeconds(60));
    private final SlidingWindowIpRateLimiter passwordResetIpLimiter =
        new SlidingWindowIpRateLimiter(10, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter loginIpLimiter;
    private final SlidingWindowIpRateLimiter registerIpLimiter;
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    public AuthService(
        AppUserRepository appUserRepository,
        AuthSessionRepository authSessionRepository,
        AuthRefreshTokenRepository authRefreshTokenRepository,
        SpringDataUserActionTokenRepository actionTokenRepository,
        ApplicationEventPublisher eventPublisher,
        PasswordEncoder passwordEncoder,
        JwtTokenService jwtTokenService,
        Clock clock,
        @Value("${app.security.session.idle-days:7}") long idleDays,
        @Value("${app.security.session.absolute-days:30}") long absoluteDays,
        @Value("${app.security.platform-admin-emails:admin@dipxinh.vn}") List<String> platformAdminEmails,
        @Value("${app.security.bootstrap-admin.email:}") String bootstrapAdminEmail,
        @Value("${app.public-url:http://localhost:5173}") String publicUrl,
        @Value("${app.mail.require-email-verification:true}") boolean requireEmailVerification,
        @Value("${app.security.rate-limit.auth-per-ip-10m:20}") int authPerIp10m
    ) {
        this.appUserRepository = appUserRepository;
        this.authSessionRepository = authSessionRepository;
        this.authRefreshTokenRepository = authRefreshTokenRepository;
        this.actionTokenRepository = actionTokenRepository;
        this.eventPublisher = eventPublisher;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.clock = clock;
        this.idleDays = idleDays;
        this.absoluteDays = absoluteDays;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
        this.requireEmailVerification = requireEmailVerification;
        int effectiveAuthLimit = Math.max(1, authPerIp10m);
        this.loginIpLimiter = new SlidingWindowIpRateLimiter(effectiveAuthLimit, Duration.ofMinutes(10));
        this.registerIpLimiter = new SlidingWindowIpRateLimiter(effectiveAuthLimit, Duration.ofMinutes(10));
        Set<String> admins = platformAdminEmails.stream()
            .filter(email -> email != null && !email.isBlank())
            .map(email -> email.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
        if (bootstrapAdminEmail != null && !bootstrapAdminEmail.isBlank()) {
            admins.add(bootstrapAdminEmail.trim().toLowerCase(Locale.ROOT));
        }
        this.platformAdminEmails = Set.copyOf(admins);
    }

    public boolean isPlatformAdmin(String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        return platformAdminEmails.contains(email.trim().toLowerCase(Locale.ROOT));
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

        if (requireEmailVerification && !existedUser.isEmailVerified()) {
            throw new ForbiddenException("EMAIL_NOT_VERIFIED", "Vui lòng xác minh email trước khi đăng nhập.");
        }

        return existedUser;
    }

    @Transactional
    public AppUser register(String email, String rawPassword, String displayName) {
        return register(email, rawPassword, displayName, null);
    }

    @Transactional
    public AppUser register(String email, String rawPassword, String displayName, String redirect) {
        return register(email, rawPassword, displayName, redirect, null);
    }

    @Transactional
    public AppUser register(String email, String rawPassword, String displayName, String redirect, String clientIp)
    {
        if (clientIp != null && !clientIp.isBlank()) {
            registerIpLimiter.enforce(
                clientIp,
                Instant.now(clock),
                "TOO_MANY_REGISTER_ATTEMPTS",
                "Bạn thao tác đăng ký quá nhanh, vui lòng thử lại sau ít phút."
            );
        }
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
            UserStatus.ACTIVE,
            null
        );

        AppUser saved = appUserRepository.save(user);
        issueAndEnqueueVerificationEmail(saved, Instant.now(clock), sanitizeRedirectPath(redirect));
        return saved;
    }

    @Transactional
    public AppUser registerBootstrapAdmin(String email, String rawPassword, String displayName) {
        return registerVerifiedUser(email, rawPassword, displayName);
    }

    @Transactional
    public AppUser registerVerifiedUser(String email, String rawPassword, String displayName) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (appUserRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException("Email has been used.");
        }
        String passwordHash = passwordEncoder.encode(rawPassword);
        AppUser user = new AppUser(
            null,
            normalizedEmail,
            passwordHash,
            displayName,
            UserStatus.ACTIVE,
            Instant.now(clock)
        );
        return appUserRepository.save(user);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException("INVALID_VERIFICATION_TOKEN", "Liên kết xác minh email không hợp lệ hoặc đã hết hạn.");
        }
        String tokenHash = TokenHashUtils.hashSha256(rawToken.trim());
        UserActionTokenEntity token = actionTokenRepository.findByTokenHashAndTokenType(tokenHash, TOKEN_TYPE_EMAIL_VERIFY)
            .orElseThrow(() -> new BusinessRuleException("INVALID_VERIFICATION_TOKEN", "Liên kết xác minh email không hợp lệ hoặc đã hết hạn."));

        Instant now = Instant.now(clock);
        if (token.getUsedAt() != null || !now.isBefore(token.getExpiresAt())) {
            throw new BusinessRuleException("INVALID_VERIFICATION_TOKEN", "Liên kết xác minh email không hợp lệ hoặc đã hết hạn.");
        }

        AppUser user = appUserRepository.findById(token.getUserId())
            .orElseThrow(() -> new BusinessRuleException("INVALID_VERIFICATION_TOKEN", "Tài khoản không tồn tại."));

        token.markUsed(now);
        actionTokenRepository.save(token);

        if (!user.isEmailVerified()) {
            AppUser verifiedUser = new AppUser(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getDisplayName(),
                user.getStatus(),
                now
            );
            appUserRepository.save(verifiedUser);
        }
    }

    @Transactional
    public void resendVerification(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        appUserRepository.findByEmail(normalizedEmail).ifPresent(user -> {
            if (!user.canLogin() || user.isEmailVerified()) {
                return;
            }
            Instant now = Instant.now(clock);
            actionTokenRepository.findFirstByUserIdAndTokenTypeOrderByCreatedAtDesc(user.getId(), TOKEN_TYPE_EMAIL_VERIFY)
                .ifPresent(latest -> {
                    if (latest.getCreatedAt().plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(now)) {
                        throw new TooManyRequestsException("VERIFICATION_RESEND_TOO_FAST", "Vui lòng đợi 60 giây trước khi gửi lại email kích hoạt.");
                    }
                });
            actionTokenRepository.invalidateUnusedByUserIdAndType(user.getId(), TOKEN_TYPE_EMAIL_VERIFY, now);
            issueAndEnqueueVerificationEmail(user, now, null);
        });
    }

    private void issueAndEnqueueVerificationEmail(AppUser user, Instant now, String sanitizedRedirect) {
        String rawToken = TokenHashUtils.generateRandomOpaqueToken();
        String tokenHash = TokenHashUtils.hashSha256(rawToken);
        Instant expiresAt = now.plus(EMAIL_VERIFY_TTL_HOURS, ChronoUnit.HOURS);
        actionTokenRepository.save(new UserActionTokenEntity(
            user.getId(),
            TOKEN_TYPE_EMAIL_VERIFY,
            tokenHash,
            expiresAt,
            now
        ));

        String verifyLink = publicUrl + "/verify-email?token=" + rawToken
            + (sanitizedRedirect != null
                ? "&redirect=" + URLEncoder.encode(sanitizedRedirect, StandardCharsets.UTF_8)
                : "");
        String displayName = user.getDisplayName() != null && !user.getDisplayName().isBlank()
            ? user.getDisplayName()
            : user.getEmail();
        String subject = "[DịpXinh] Kích hoạt tài khoản của bạn";
        String text = "Xin chào " + displayName + ",\n\n"
            + "Vui lòng mở liên kết sau để kích hoạt tài khoản DịpXinh (hiệu lực trong 24 giờ):\n"
            + verifyLink + "\n\nNếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email.";
        String html = "<p>Xin chào <strong>" + escapeHtml(displayName) + "</strong>,</p>"
            + "<p>Vui lòng nhấn nút bên dưới để kích hoạt tài khoản DịpXinh (hiệu lực trong 24 giờ):</p>"
            + "<p><a href=\"" + verifyLink + "\" style=\"display:inline-block;padding:10px 18px;background:#111827;color:#ffffff;text-decoration:none;border-radius:6px;\">Kích hoạt tài khoản</a></p>"
            + "<p>Hoặc dán liên kết: <a href=\"" + verifyLink + "\">" + verifyLink + "</a></p>";

        eventPublisher.publishEvent(new EmailOutboxRequestEvent(
            null, "USER_EMAIL_VERIFICATION", user.getId(), user.getEmail(), subject, html, text
        ));
    }

    @Transactional
    public LoginResult login(String email, String rawPassword, String clientLabel) {
        return login(email, rawPassword, clientLabel, null);
    }

    @Transactional
    public LoginResult login(String email, String rawPassword, String clientLabel, String clientIp) {
        Instant now = Instant.now(clock);
        if (clientIp != null && !clientIp.isBlank()) {
            loginIpLimiter.enforce(
                clientIp,
                now,
                "TOO_MANY_LOGIN_ATTEMPTS",
                "Quá nhiều lần đăng nhập từ địa chỉ này, vui lòng thử lại sau ít phút."
            );
        }
        AppUser user = authenticate(email, rawPassword);
        Instant absoluteExpiry = now.plus(absoluteDays, ChronoUnit.DAYS);
        Instant refreshExpiry = now.plus(idleDays, ChronoUnit.DAYS);

        String normalizedClientLabel = normalizeClientLabel(clientLabel);
        AuthSession newSession = new AuthSession(
            null,
            user.getId(),
            normalizedClientLabel,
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

        AuthSession session = authSessionRepository.findForUpdateById(oldToken.sessionId())
            .orElseThrow(InvalidCredentialsException::new);

        Instant now = Instant.now(clock);

        // 1. PHÁT HIỆN REPLAY ATTACK (Token đã dùng, đã bị thu hồi hoặc session đã bị thu hồi)
        if (oldToken.usedAt() != null || oldToken.revokedAt() != null || session.revokedAt() != null) {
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
            if (session.revokedAt() == null) {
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
            }
            authRefreshTokenRepository.revokeAllBySessionId(session.id(), now);

            throw new InvalidCredentialsException();
        }

        // Hết hạn tự nhiên theo absoluteExpiresAt (không phải replay attack)
        if (!session.isActive(now) || !now.isBefore(oldToken.expiresAt())) {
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
        if (!user.canLogin()) {
            throw new InvalidCredentialsException();
        }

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
            if (session.revokedAt() != null) {
                return;
            }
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
            user.getStatus(),
            user.getEmailVerifiedAt()
        );
        appUserRepository.save(updatedUser);

        Instant now = Instant.now(clock);
        authSessionRepository.revokeAllByUserId(userId, now, "PASSWORD_CHANGED");
        authRefreshTokenRepository.revokeAllByUserId(userId, now);
    }

    @Transactional
    public void requestPasswordReset(String email) {
        requestPasswordReset(email, null);
    }

    @Transactional
    public void requestPasswordReset(String email, String clientIp) {
        if (email == null || email.isBlank()) {
            return;
        }
        Instant now = Instant.now(clock);
        if (clientIp != null && !clientIp.isBlank()) {
            passwordResetIpLimiter.enforce(
                clientIp,
                now,
                "TOO_MANY_PASSWORD_RESET_REQUESTS",
                "Bạn yêu cầu đặt lại mật khẩu quá nhiều lần, vui lòng thử lại sau ít phút."
            );
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        passwordResetEmailCooldown.enforce(
            normalizedEmail,
            now,
            "PASSWORD_RESET_TOO_FAST",
            "Vui lòng đợi ít nhất 60 giây trước khi gửi lại yêu cầu đặt lại mật khẩu."
        );
        appUserRepository.findByEmail(normalizedEmail).ifPresent(user -> {
            if (!user.canLogin()) {
                return;
            }
            actionTokenRepository.invalidateUnusedByUserIdAndType(user.getId(), TOKEN_TYPE_PASSWORD_RESET, now);
            String rawToken = TokenHashUtils.generateRandomOpaqueToken();
            String tokenHash = TokenHashUtils.hashSha256(rawToken);
            Instant expiresAt = now.plus(PASSWORD_RESET_TTL_MINUTES, ChronoUnit.MINUTES);
            actionTokenRepository.save(new UserActionTokenEntity(
                user.getId(),
                TOKEN_TYPE_PASSWORD_RESET,
                tokenHash,
                expiresAt,
                now
            ));

            String resetLink = publicUrl + "/reset-password?token=" + rawToken;
            String subject = "[DịpXinh] Đặt lại mật khẩu tài khoản";
            String text = "Mở liên kết sau để đặt lại mật khẩu (hiệu lực 15 phút):\n" + resetLink;
            String html = "<p>Bạn vừa yêu cầu đặt lại mật khẩu tài khoản DịpXinh.</p>"
                + "<p><a href=\"" + resetLink + "\" style=\"display:inline-block;padding:10px 18px;background:#111827;color:#ffffff;text-decoration:none;border-radius:6px;\">Đặt lại mật khẩu</a></p>"
                + "<p>Liên kết có hiệu lực trong 15 phút.</p>";
            eventPublisher.publishEvent(new EmailOutboxRequestEvent(
                null, "USER_PASSWORD_RESET", user.getId(), normalizedEmail, subject, html, text
            ));

            log.info("Password reset requested for email={} expiresAt={}", normalizedEmail, expiresAt);
        });
    }

    private String normalizeClientLabel(String clientLabel) {
        if (clientLabel == null || clientLabel.isBlank()) {
            return "Unknown Client";
        }
        String trimmed = clientLabel.trim();
        return trimmed.length() <= MAX_CLIENT_LABEL_LENGTH
            ? trimmed
            : trimmed.substring(0, MAX_CLIENT_LABEL_LENGTH);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired.");
        }

        String tokenHash = TokenHashUtils.hashSha256(rawToken.trim());
        UserActionTokenEntity token = actionTokenRepository.findByTokenHashAndTokenType(tokenHash, TOKEN_TYPE_PASSWORD_RESET)
            .orElseThrow(() -> new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired."));
        Instant now = Instant.now(clock);

        if (token.getUsedAt() != null || !now.isBefore(token.getExpiresAt())) {
            throw new BusinessRuleException("INVALID_RESET_TOKEN", "Password reset token is invalid or expired.");
        }

        AppUser user = appUserRepository.findById(token.getUserId())
            .orElseThrow(() -> new BusinessRuleException("INVALID_RESET_TOKEN",
                "Password reset token is invalid or expired."));

        if (!user.canLogin()) {
            throw new BusinessRuleException("USER_NOT_ACTIVE", "Tài khoản đã bị khóa hoặc vô hiệu hóa.");
        }

        token.markUsed(now);
        actionTokenRepository.save(token);

        String newHash = passwordEncoder.encode(newPassword);
        AppUser updatedUser = new AppUser(
            user.getId(),
            user.getEmail(),
            newHash,
            user.getDisplayName(),
            user.getStatus(),
            user.getEmailVerifiedAt() != null ? user.getEmailVerifiedAt() : now
        );
        appUserRepository.save(updatedUser);

        authSessionRepository.revokeAllByUserId(user.getId(), now,
            "PASSWORD_RESET");
        authRefreshTokenRepository.revokeAllByUserId(user.getId(), now);
    }

    private static String sanitizeRedirectPath(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 256) return null;
        if (!trimmed.startsWith("/") || trimmed.startsWith("//")) return null;
        if (trimmed.indexOf('\r') >= 0 || trimmed.indexOf('\n') >= 0) return null;
        return trimmed;
    }

    private String escapeHtml(String value) {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
