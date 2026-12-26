package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.domain.ChatConversation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatConversationRepository {
    ChatConversation save(ChatConversation conversation);

    Optional<ChatConversation> findByShopIdAndId(UUID shopId, UUID conversationId);

    Optional<ChatConversation> findForUpdateByShopIdAndId(UUID shopId, UUID conversationId);

    Optional<ChatConversation> findLatestOpenByShopIdAndCustomerUserId(UUID shopId, UUID customerUserId);

    List<ChatConversation> findAllByShopId(UUID shopId, String filter);

    int countUnreadForShop(UUID shopId);
}
