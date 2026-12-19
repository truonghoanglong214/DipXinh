package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.AuthRefreshTokenRepository;
import com.dipxinh.identity.internal.application.port.out.AuthSessionRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.UserStatus;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PlatformUserService {

    public record PlatformUserSummary(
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

    private final TenantGuard tenantGuard;
    private final JdbcTemplate jdbcTemplate;
    private final AppUserRepository appUserRepository;
    private final AuthSessionRepository authSessionRepository;
    private final AuthRefreshTokenRepository authRefreshTokenRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final EntityManager entityManager;
    private final Clock clock;
    private final Set<String> platformAdminEmails;

    public PlatformUserService(
        TenantGuard tenantGuard,
        JdbcTemplate jdbcTemplate,
        AppUserRepository appUserRepository,
        AuthSessionRepository authSessionRepository,
        AuthRefreshTokenRepository authRefreshTokenRepository,
        ShopProvisioningPort shopProvisioningPort,
        EntityManager entityManager,
        Clock clock,
        @Value("${app.security.platform-admin-emails:admin@dipxinh.vn}") String platformAdminEmailsRaw,
        @Value("${app.security.bootstrap-admin.email:}") String bootstrapAdminEmail
    ) {
        this.tenantGuard = tenantGuard;
        this.jdbcTemplate = jdbcTemplate;
        this.appUserRepository = appUserRepository;
        this.authSessionRepository = authSessionRepository;
        this.authRefreshTokenRepository = authRefreshTokenRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.entityManager = entityManager;
        this.clock = clock;
        Set<String> admins = Arrays.stream(platformAdminEmailsRaw.split(","))
            .map(s -> s.trim().toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
        if (bootstrapAdminEmail != null && !bootstrapAdminEmail.isBlank()) {
            admins.add(bootstrapAdminEmail.trim().toLowerCase(Locale.ROOT));
        }
        this.platformAdminEmails = Set.copyOf(admins);
    }

    @Transactional(readOnly = true)
    public List<PlatformUserSummary> listUsers(UUID actorUserId, String query, String status, int limit) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        int safeLimit = Math.max(1, Math.min(limit, 200));
        StringBuilder sql = new StringBuilder(
            """
            SELECT u.id,
                   u.email,
                   u.display_name,
                   u.status,
                   u.email_verified_at,
                   u.created_at,
                   (SELECT COUNT(*) FROM shops s WHERE s.owner_user_id = u.id) AS owned_shop_count,
                   (SELECT COUNT(*) FROM auth_sessions sess
                    WHERE sess.user_id = u.id
                      AND sess.revoked_at IS NULL
                      AND sess.absolute_expires_at > ?) AS active_session_count
            FROM app_users u
            WHERE 1 = 1
            """
        );

        List<Object> params = new ArrayList<>();
        params.add(Timestamp.from(Instant.now(clock)));

        if (query != null && !query.isBlank()) {
            String likePattern = "%" + query.trim().toLowerCase() + "%";
            sql.append(" AND (LOWER(u.email) LIKE ? OR LOWER(COALESCE(u.display_name, '')) LIKE ?)");
            params.add(likePattern);
            params.add(likePattern);
        }

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND u.status = ?");
            params.add(status.trim().toUpperCase());
        }

        sql.append(" ORDER BY u.created_at DESC LIMIT ?");
        params.add(safeLimit);

        return jdbcTemplate.query(
            sql.toString(),
            (rs, rowNum) -> {
                Timestamp verifiedTs = rs.getTimestamp("email_verified_at");
                Instant verifiedAt = verifiedTs != null ? verifiedTs.toInstant() : null;
                Timestamp createdTs = rs.getTimestamp("created_at");
                Instant createdAt = createdTs != null ? createdTs.toInstant() : Instant.now(clock);
                String email = rs.getString("email");
                return new PlatformUserSummary(
                    rs.getObject("id", UUID.class),
                    email,
                    rs.getString("display_name"),
                    UserStatus.valueOf(rs.getString("status")),
                    verifiedAt != null,
                    verifiedAt,
                    rs.getLong("owned_shop_count"),
                    rs.getLong("active_session_count"),
                    isPlatformAdminEmail(email),
                    createdAt
                );
            },
            params.toArray()
        );
    }

    @Transactional
    public PlatformUserSummary verifyEmailManually(UUID targetUserId, UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        AppUser user = appUserRepository.findById(targetUserId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng"));

        if (!user.isEmailVerified()) {
            Instant now = Instant.now(clock);
            appUserRepository.save(new AppUser(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getDisplayName(),
                user.getStatus(),
                now
            ));
            entityManager.flush();

            shopProvisioningPort.recordAuditLog(
                null,
                actorUserId,
                "PLATFORM_VERIFY_USER_EMAIL",
                "USER",
                targetUserId,
                Map.of("emailVerified", false),
                Map.of("emailVerified", true, "email", user.getEmail())
            );
        }

        return findSummaryById(targetUserId);
    }

    @Transactional
    public PlatformUserSummary updateUserStatus(UUID targetUserId, UUID actorUserId, UserStatus newStatus, String reason) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        if (targetUserId.equals(actorUserId)) {
            throw new BusinessRuleException("CANNOT_MODIFY_SELF_STATUS", "Không thể tự khóa hoặc vô hiệu hóa tài khoản đang đăng nhập");
        }

        AppUser user = appUserRepository.findById(targetUserId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng"));

        if (isPlatformAdminEmail(user.getEmail())) {
            throw new ForbiddenException("CANNOT_MODIFY_PLATFORM_ADMIN", "Không thể thay đổi trạng thái của tài khoản Quản trị viên sàn khác");
        }

        Instant now = Instant.now(clock);
        appUserRepository.save(new AppUser(
            user.getId(),
            user.getEmail(),
            user.getPasswordHash(),
            user.getDisplayName(),
            newStatus,
            user.getEmailVerifiedAt()
        ));
        entityManager.flush();

        if (newStatus == UserStatus.LOCKED || newStatus == UserStatus.DISABLED) {
            authSessionRepository.revokeAllByUserId(targetUserId, now, "PLATFORM_ADMIN_LOCK");
            authRefreshTokenRepository.revokeAllByUserId(targetUserId, now);
        }

        shopProvisioningPort.recordAuditLog(
            null,
            actorUserId,
            "PLATFORM_CHANGE_USER_STATUS",
            "USER",
            targetUserId,
            Map.of("status", user.getStatus().name()),
            Map.of("status", newStatus.name(), "reason", reason == null ? "" : reason.trim())
        );

        return findSummaryById(targetUserId);
    }

    @Transactional
    public void revokeAllUserSessions(UUID targetUserId, UUID actorUserId, String reason) {
        tenantGuard.requirePlatformAdmin(actorUserId);

        AppUser user = appUserRepository.findById(targetUserId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng"));

        if (!targetUserId.equals(actorUserId) && isPlatformAdminEmail(user.getEmail())) {
            throw new ForbiddenException("CANNOT_MODIFY_PLATFORM_ADMIN", "Không thể thu hồi phiên của Quản trị viên sàn khác");
        }

        Instant now = Instant.now(clock);
        authSessionRepository.revokeAllByUserId(targetUserId, now, "PLATFORM_ADMIN_REVOKE");
        authRefreshTokenRepository.revokeAllByUserId(targetUserId, now);

        shopProvisioningPort.recordAuditLog(
            null,
            actorUserId,
            "PLATFORM_REVOKE_USER_SESSIONS",
            "USER",
            targetUserId,
            null,
            Map.of("email", user.getEmail(), "reason", reason == null ? "" : reason.trim())
        );
    }

    private boolean isPlatformAdminEmail(String email) {
        if (email == null) {
            return false;
        }
        return platformAdminEmails.contains(email.trim().toLowerCase(Locale.ROOT));
    }

    private PlatformUserSummary findSummaryById(UUID userId) {
        List<PlatformUserSummary> rows = jdbcTemplate.query(
            """
            SELECT u.id,
                   u.email,
                   u.display_name,
                   u.status,
                   u.email_verified_at,
                   u.created_at,
                   (SELECT COUNT(*) FROM shops s WHERE s.owner_user_id = u.id) AS owned_shop_count,
                   (SELECT COUNT(*) FROM auth_sessions sess
                    WHERE sess.user_id = u.id
                      AND sess.revoked_at IS NULL
                      AND sess.absolute_expires_at > ?) AS active_session_count
            FROM app_users u
            WHERE u.id = ?
            """,
            (rs, rowNum) -> {
                Timestamp verifiedTs = rs.getTimestamp("email_verified_at");
                Instant verifiedAt = verifiedTs != null ? verifiedTs.toInstant() : null;
                Timestamp createdTs = rs.getTimestamp("created_at");
                Instant createdAt = createdTs != null ? createdTs.toInstant() : Instant.now(clock);
                String email = rs.getString("email");
                return new PlatformUserSummary(
                    rs.getObject("id", UUID.class),
                    email,
                    rs.getString("display_name"),
                    UserStatus.valueOf(rs.getString("status")),
                    verifiedAt != null,
                    verifiedAt,
                    rs.getLong("owned_shop_count"),
                    rs.getLong("active_session_count"),
                    isPlatformAdminEmail(email),
                    createdAt
                );
            },
            Timestamp.from(Instant.now(clock)),
            userId
        );
        return rows.stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng"));
    }
}
