package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.domain.TicketPriority;
import com.dipxinh.support.internal.domain.TicketStatus;
import com.dipxinh.support.internal.infrastructure.entity.SupportTicketEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataSupportTicketRepository extends JpaRepository<SupportTicketEntity, UUID> {

    Optional<SupportTicketEntity> findByShopIdAndId(UUID shopId, UUID id);

    List<SupportTicketEntity> findAllByShopIdOrderByUpdatedAtDesc(UUID shopId);

    List<SupportTicketEntity> findAllByShopIdAndStatusOrderByUpdatedAtDesc(UUID shopId, TicketStatus status);

    @Query("""
        SELECT t FROM SupportTicketEntity t
        WHERE (:status IS NULL OR t.status = :status)
          AND (:priority IS NULL OR t.priority = :priority)
          AND (:shopId IS NULL OR t.shopId = :shopId)
          AND (LOWER(t.ticketCode) LIKE :searchPattern OR LOWER(t.subject) LIKE :searchPattern)
        ORDER BY t.updatedAt DESC
        """)
    List<SupportTicketEntity> searchForPlatform(
        @Param("status") TicketStatus status,
        @Param("priority") TicketPriority priority,
        @Param("shopId") UUID shopId,
        @Param("searchPattern") String searchPattern,
        Pageable pageable
    );

    long countByShopIdAndCreatedAtGreaterThanEqual(UUID shopId, Instant since);

    @Query(value = """
        SELECT * FROM support_tickets
        WHERE ai_triage_status = 'PENDING'
          AND ai_triage_next_attempt_at <= :now
        ORDER BY created_at ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<SupportTicketEntity> findPendingForTriageSkipLocked(
        @Param("now") Instant now,
        @Param("limit") int limit
    );
}
