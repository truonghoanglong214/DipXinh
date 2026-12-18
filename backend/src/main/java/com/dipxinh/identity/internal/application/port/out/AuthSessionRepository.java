package com.dipxinh.identity.internal.application.port.out;

import com.dipxinh.identity.internal.domain.AuthSession;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuthSessionRepository {
    AuthSession save(AuthSession authSession);
    Optional<AuthSession> findById(UUID id);
    Optional<AuthSession> findForUpdateById(UUID id);
    List<AuthSession> findActiveByUserId(UUID userId, Instant now);
    void revokeAllByUserId(UUID userId, Instant revokedAt, String reason);
}
