package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.application.port.out.SupportTicketMessageRepository;
import com.dipxinh.support.internal.domain.SupportTicketMessage;
import com.dipxinh.support.internal.infrastructure.entity.SupportTicketMessageEntity;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaSupportTicketMessageRepositoryAdapter implements SupportTicketMessageRepository {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final SpringDataSupportTicketMessageRepository repo;
    private final ObjectMapper objectMapper;

    public JpaSupportTicketMessageRepositoryAdapter(
        SpringDataSupportTicketMessageRepository repo,
        ObjectMapper objectMapper
    ) {
        this.repo = repo;
        this.objectMapper = objectMapper;
    }

    @Override
    public SupportTicketMessage save(SupportTicketMessage m) {
        String attachmentsJson;
        try {
            attachmentsJson = objectMapper.writeValueAsString(m.attachments() != null ? m.attachments() : List.of());
        } catch (Exception ex) {
            attachmentsJson = "[]";
        }
        SupportTicketMessageEntity saved = repo.save(new SupportTicketMessageEntity(
            m.id(),
            m.ticketId(),
            m.senderUserId(),
            m.senderRole(),
            m.body(),
            attachmentsJson,
            m.internalNote(),
            m.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public List<SupportTicketMessage> findAllByTicketId(UUID ticketId, boolean includeInternalNotes) {
        List<SupportTicketMessageEntity> rows = includeInternalNotes
            ? repo.findAllByTicketIdOrderByCreatedAtAsc(ticketId)
            : repo.findAllByTicketIdAndInternalNoteFalseOrderByCreatedAtAsc(ticketId);
        return rows.stream().map(this::toDomain).toList();
    }

    private SupportTicketMessage toDomain(SupportTicketMessageEntity e) {
        List<String> attachments = List.of();
        if (e.getAttachments() != null && !e.getAttachments().isBlank()) {
            try {
                attachments = objectMapper.readValue(e.getAttachments(), STRING_LIST_TYPE);
            } catch (Exception ignored) {
            }
        }
        return new SupportTicketMessage(
            e.getId(),
            e.getTicketId(),
            e.getSenderUserId(),
            e.getSenderRole(),
            e.getBody(),
            attachments,
            e.isInternalNote(),
            e.getCreatedAt()
        );
    }
}
