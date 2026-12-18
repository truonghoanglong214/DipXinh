package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.infrastructure.entity.AuthSessionEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataAuthSessionRepository
    extends JpaRepository<AuthSessionEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AuthSessionEntity s WHERE s.id = :id")
    Optional<AuthSessionEntity> findForUpdateById(@Param("id") UUID id);

    List<AuthSessionEntity> findByUserIdAndRevokedAtIsNullAndAbsoluteExpiresAtAfterOrderByLastUsedAtDesc(
        UUID userId,
        Instant now
    );

    @Modifying
    @Query("""
            UPDATE AuthSessionEntity s
            SET s.revokedAt = :revokedAt,
                s.revocationReason = :reason
            WHERE s.userId = :userId
              AND s.revokedAt IS NULL
            """)
    void revokeAllByUserId(
        @Param("userId") UUID userId,
        @Param("revokedAt") Instant revokedAt,
        @Param("reason") String reason
    );
}
