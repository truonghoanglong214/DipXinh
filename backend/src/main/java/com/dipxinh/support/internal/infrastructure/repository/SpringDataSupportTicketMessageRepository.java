package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.infrastructure.entity.SupportTicketMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataSupportTicketMessageRepository extends JpaRepository<SupportTicketMessageEntity, UUID> {

    List<SupportTicketMessageEntity> findAllByTicketIdOrderByCreatedAtAsc(UUID ticketId);

    List<SupportTicketMessageEntity> findAllByTicketIdAndInternalNoteFalseOrderByCreatedAtAsc(UUID ticketId);
}
