package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.application.port.out.SupportTicketRepository;
import com.dipxinh.support.internal.domain.*;
import com.dipxinh.support.internal.infrastructure.entity.SupportTicketEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSupportTicketRepositoryAdapter implements SupportTicketRepository {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final SpringDataSupportTicketRepository repo;
    private final ObjectMapper objectMapper;

    public JpaSupportTicketRepositoryAdapter(SpringDataSupportTicketRepository repo, ObjectMapper objectMapper) {
        this.repo = repo;
        this.objectMapper = objectMapper;
    }

    @Override
    public SupportTicket save(SupportTicket t) {
        SupportTicketEntity saved = repo.save(toEntity(t));
        return toDomain(saved);
    }

    @Override
    public Optional<SupportTicket> findById(UUID ticketId) {
        return repo.findById(ticketId).map(this::toDomain);
    }

    @Override
    public Optional<SupportTicket> findByShopIdAndId(UUID shopId, UUID ticketId) {
        return repo.findByShopIdAndId(shopId, ticketId).map(this::toDomain);
    }

    @Override
    public List<SupportTicket> findAllByShopId(UUID shopId, TicketStatus status) {
        List<SupportTicketEntity> rows = status != null
            ? repo.findAllByShopIdAndStatusOrderByUpdatedAtDesc(shopId, status)
            : repo.findAllByShopIdOrderByUpdatedAtDesc(shopId);
        return rows.stream().map(this::toDomain).toList();
    }

    @Override
    public List<SupportTicket> findAllForPlatform(TicketStatus status, TicketPriority priority, UUID shopId, String search) {
        String q = search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;
        return repo.findAll().stream()
            .filter(e -> status == null || e.getStatus() == status)
            .filter(e -> priority == null || e.getPriority() == priority)
            .filter(e -> shopId == null || e.getShopId().equals(shopId))
            .filter(e -> q == null
                || e.getTicketCode().toLowerCase(Locale.ROOT).contains(q)
                || e.getSubject().toLowerCase(Locale.ROOT).contains(q))
            .sorted((a, b) -> b.getUpdatedAt().compareTo(a.getUpdatedAt()))
            .map(this::toDomain)
            .toList();
    }

    @Override
    public long countByShopIdSince(UUID shopId, Instant since) {
        return repo.countByShopIdAndCreatedAtGreaterThanEqual(shopId, since);
    }

    @Override
    @Transactional
    public List<SupportTicket> claimPendingTriageBatch(Instant now, int limit) {
        List<SupportTicketEntity> claimed = repo.findPendingForTriageSkipLocked(now, limit);
        List<SupportTicket> results = new ArrayList<>();
        for (SupportTicketEntity e : claimed) {
            SupportTicket domain = toDomain(e);
            SupportTicket processing = new SupportTicket(
                domain.id(),
                domain.ticketCode(),
                domain.shopId(),
                domain.createdByUserId(),
                domain.category(),
                domain.priority(),
                domain.status(),
                domain.subject(),
                domain.description(),
                domain.pageUrl(),
                domain.attachments(),
                AiTriageStatus.PROCESSING,
                domain.aiTriageAttempts(),
                domain.aiTriageNextAttemptAt(),
                domain.aiTriageResult(),
                domain.assignedAdminUserId(),
                domain.resolvedAt(),
                domain.closedAt(),
                domain.createdAt(),
                now
            );
            results.add(save(processing));
        }
        return results;
    }

    private SupportTicketEntity toEntity(SupportTicket t) {
        return new SupportTicketEntity(
            t.id(),
            t.ticketCode(),
            t.shopId(),
            t.createdByUserId(),
            t.category(),
            t.priority(),
            t.status(),
            t.subject(),
            t.description(),
            t.pageUrl(),
            writeJson(t.attachments() != null ? t.attachments() : List.of(), "[]"),
            t.aiTriageStatus(),
            t.aiTriageAttempts(),
            t.aiTriageNextAttemptAt(),
            t.aiTriageResult() != null ? writeJson(t.aiTriageResult(), null) : null,
            t.assignedAdminUserId(),
            t.resolvedAt(),
            t.closedAt(),
            t.createdAt(),
            t.updatedAt()
        );
    }

    private SupportTicket toDomain(SupportTicketEntity e) {
        return new SupportTicket(
            e.getId(),
            e.getTicketCode(),
            e.getShopId(),
            e.getCreatedByUserId(),
            e.getCategory(),
            e.getPriority(),
            e.getStatus(),
            e.getSubject(),
            e.getDescription(),
            e.getPageUrl(),
            readStringList(e.getAttachments()),
            e.getAiTriageStatus(),
            e.getAiTriageAttempts(),
            e.getAiTriageNextAttemptAt(),
            readTriageResult(e.getAiTriageResult()),
            e.getAssignedAdminUserId(),
            e.getResolvedAt(),
            e.getClosedAt(),
            e.getCreatedAt(),
            e.getUpdatedAt()
        );
    }

    private String writeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private AiTriageResult readTriageResult(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AiTriageResult.class);
        } catch (Exception ex) {
            return null;
        }
    }
}
