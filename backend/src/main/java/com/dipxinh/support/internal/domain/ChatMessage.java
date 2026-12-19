package com.dipxinh.support.internal.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record ChatMessage(
    UUID id,
    UUID conversationId,
    UUID shopId,
    ChatSenderType senderType,
    UUID senderUserId,
    String body,
    List<String> attachments,
    List<StylistProductCard> structuredCards,
    Map<String, Object> metadata,
    Instant createdAt
) {}
