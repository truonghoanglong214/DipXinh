package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.domain.SupportTicketMessage;

import java.util.List;
import java.util.UUID;

public interface SupportTicketMessageRepository {
    SupportTicketMessage save(SupportTicketMessage message);

    List<SupportTicketMessage> findAllByTicketId(UUID ticketId, boolean includeInternalNotes);
}
