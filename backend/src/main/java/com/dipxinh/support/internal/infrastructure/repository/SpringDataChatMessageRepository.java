package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.domain.ChatSenderType;
import com.dipxinh.support.internal.infrastructure.entity.ChatMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SpringDataChatMessageRepository extends JpaRepository<ChatMessageEntity, UUID> {
    List<ChatMessageEntity> findAllByConversationIdOrderByCreatedAtAsc(UUID conversationId);

    long countByShopIdAndSenderTypeAndCreatedAtGreaterThanEqual(UUID shopId, ChatSenderType senderType, Instant since);
}
