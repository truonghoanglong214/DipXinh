package com.dipxinh.support.internal.web.dto;

import com.dipxinh.support.internal.domain.ChatAiMode;
import com.dipxinh.support.internal.domain.ChatConversation;
import com.dipxinh.support.internal.domain.ChatMessage;
import com.dipxinh.support.internal.domain.ChatSenderType;
import com.dipxinh.support.internal.domain.StylistProductCard;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ChatWebDtos {
    private ChatWebDtos() {}

    public record StartConversationRequest(String guestName, String guestPhone) {}

    public record SendChatMessageRequest(String body, List<String> attachments) {}

    public record UpdateGuestContactRequest(String guestName, String guestPhone) {}

    public record UpdateAiModeRequest(ChatAiMode aiMode) {}

    public record UpdateConversationStatusRequest(String status) {}

    public record ChatConversationResponse(
        UUID id,
        UUID shopId,
        UUID customerUserId,
        UUID customerProfileId,
        String guestName,
        String guestPhone,
        String status,
        ChatAiMode aiMode,
        String aiSummary,
        int aiTurnsUsed,
        String lastMessagePreview,
        Instant lastMessageAt,
        int unreadForShop,
        int unreadForCustomer,
        Instant createdAt,
        Instant updatedAt
    ) {
        public static ChatConversationResponse fromDomain(ChatConversation c) {
            return new ChatConversationResponse(
                c.id(), c.shopId(), c.customerUserId(), c.customerProfileId(),
                c.guestName(), c.guestPhone(), c.status(), c.aiMode(),
                c.aiSummary(), c.aiTurnsUsed(), c.lastMessagePreview(), c.lastMessageAt(),
                c.unreadForShop(), c.unreadForCustomer(), c.createdAt(), c.updatedAt()
            );
        }
    }

    public record StartConversationResponse(
        ChatConversationResponse conversation,
        String visitorToken
    ) {}

    public record ChatMessageResponse(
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
    ) {
        public static ChatMessageResponse fromDomain(ChatMessage m) {
            return new ChatMessageResponse(
                m.id(), m.conversationId(), m.shopId(), m.senderType(),
                m.senderUserId(), m.body(), m.attachments(),
                m.structuredCards(), m.metadata(), m.createdAt()
            );
        }
    }
}
