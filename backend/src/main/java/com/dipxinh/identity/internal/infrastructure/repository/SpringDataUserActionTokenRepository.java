package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.infrastructure.entity.UserActionTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataUserActionTokenRepository extends JpaRepository<UserActionTokenEntity, UUID> {

    Optional<UserActionTokenEntity> findByTokenHashAndTokenType(String tokenHash, String tokenType);

    Optional<UserActionTokenEntity> findFirstByUserIdAndTokenTypeOrderByCreatedAtDesc(UUID userId, String tokenType);

    @Modifying
    @Query("""
        UPDATE UserActionTokenEntity t
        SET t.usedAt = :now
        WHERE t.userId = :userId
          AND t.tokenType = :tokenType
          AND t.usedAt IS NULL
        """)
    void invalidateUnusedByUserIdAndType(
        @Param("userId") UUID userId,
        @Param("tokenType") String tokenType,
        @Param("now") Instant now
    );
}
