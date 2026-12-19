package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.domain.ChatMessage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository {
    ChatMessage save(ChatMessage message);

    List<ChatMessage> findAllByConversationId(UUID conversationId);

    long countAiMessagesByShopSince(UUID shopId, Instant since);
}
