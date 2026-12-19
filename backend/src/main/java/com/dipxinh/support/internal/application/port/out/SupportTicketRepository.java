package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.domain.SupportTicket;
import com.dipxinh.support.internal.domain.TicketPriority;
import com.dipxinh.support.internal.domain.TicketStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SupportTicketRepository {
    SupportTicket save(SupportTicket ticket);

    Optional<SupportTicket> findById(UUID ticketId);

    Optional<SupportTicket> findByShopIdAndId(UUID shopId, UUID ticketId);

    List<SupportTicket> findAllByShopId(UUID shopId, TicketStatus status);

    List<SupportTicket> findAllForPlatform(TicketStatus status, TicketPriority priority, UUID shopId, String search);

    long countByShopIdSince(UUID shopId, Instant since);

    /**
     * Claims up to {@code limit} PENDING tickets ready for triage using FOR UPDATE SKIP LOCKED
     * and transitions them to PROCESSING.
     */
    List<SupportTicket> claimPendingTriageBatch(Instant now, int limit);
}
