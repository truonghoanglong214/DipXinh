package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.application.port.out.ChatMessageRepository;
import com.dipxinh.support.internal.domain.ChatMessage;
import com.dipxinh.support.internal.domain.ChatSenderType;
import com.dipxinh.support.internal.domain.StylistProductCard;
import com.dipxinh.support.internal.infrastructure.entity.ChatMessageEntity;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class JpaChatMessageRepositoryAdapter implements ChatMessageRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
    private static final TypeReference<List<StylistProductCard>> CARD_LIST = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> META_MAP = new TypeReference<>() {};

    private final SpringDataChatMessageRepository repo;
    private final ObjectMapper objectMapper;

    public JpaChatMessageRepositoryAdapter(SpringDataChatMessageRepository repo, ObjectMapper objectMapper) {
        this.repo = repo;
        this.objectMapper = objectMapper;
    }

    @Override
    public ChatMessage save(ChatMessage m) {
        ChatMessageEntity saved = repo.save(new ChatMessageEntity(
            m.id(),
            m.conversationId(),
            m.shopId(),
            m.senderType(),
            m.senderUserId(),
            m.body(),
            writeJson(m.attachments() != null ? m.attachments() : List.of(), "[]"),
            writeJson(m.structuredCards() != null ? m.structuredCards() : List.of(), "[]"),
            writeJson(m.metadata() != null ? m.metadata() : Map.of(), "{}"),
            m.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public List<ChatMessage> findAllByConversationId(UUID conversationId) {
        return repo.findAllByConversationIdOrderByCreatedAtAsc(conversationId).stream()
            .map(this::toDomain)
            .toList();
    }

    @Override
    public long countAiMessagesByShopSince(UUID shopId, Instant since) {
        return repo.countByShopIdAndSenderTypeAndCreatedAtGreaterThanEqual(shopId, ChatSenderType.AI_STYLIST, since);
    }

    private ChatMessage toDomain(ChatMessageEntity e) {
        return new ChatMessage(
            e.getId(),
            e.getConversationId(),
            e.getShopId(),
            e.getSenderType(),
            e.getSenderUserId(),
            e.getBody(),
            readJson(e.getAttachments(), STRING_LIST, List.of()),
            readJson(e.getStructuredCards(), CARD_LIST, List.of()),
            readJson(e.getMetadata(), META_MAP, Map.of()),
            e.getCreatedAt()
        );
    }

    private String writeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private <T> T readJson(String raw, TypeReference<T> ref, T fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(raw, ref);
        } catch (Exception ex) {
            return fallback;
        }
    }
}
