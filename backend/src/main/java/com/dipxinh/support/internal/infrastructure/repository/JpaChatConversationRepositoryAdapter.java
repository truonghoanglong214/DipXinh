package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.application.port.out.ChatConversationRepository;
import com.dipxinh.support.internal.domain.ChatAiMode;
import com.dipxinh.support.internal.domain.ChatConversation;
import com.dipxinh.support.internal.infrastructure.entity.ChatConversationEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaChatConversationRepositoryAdapter implements ChatConversationRepository {

    private final SpringDataChatConversationRepository repo;

    public JpaChatConversationRepositoryAdapter(SpringDataChatConversationRepository repo) {
        this.repo = repo;
    }

    @Override
    public ChatConversation save(ChatConversation c) {
        return toDomain(repo.save(new ChatConversationEntity(
            c.id(), c.shopId(), c.customerUserId(), c.customerProfileId(),
            c.visitorTokenHash(), c.guestName(), c.guestPhone(), c.status(),
            c.aiMode(), c.aiSummary(), c.aiTurnsUsed(), c.aiInflightUntil(), c.lastMessagePreview(),
            c.lastMessageAt(), c.unreadForShop(), c.unreadForCustomer(),
            c.createdAt(), c.updatedAt()
        )));
    }

    @Override
    public Optional<ChatConversation> findByShopIdAndId(UUID shopId, UUID conversationId) {
        return repo.findByShopIdAndId(shopId, conversationId).map(this::toDomain);
    }

    @Override
    public Optional<ChatConversation> findForUpdateByShopIdAndId(UUID shopId, UUID conversationId) {
        return repo.findForUpdateByShopIdAndId(shopId, conversationId).map(this::toDomain);
    }

    @Override
    public Optional<ChatConversation> findLatestOpenByShopIdAndCustomerUserId(UUID shopId, UUID customerUserId) {
        return repo.findFirstByShopIdAndCustomerUserIdAndStatusOrderByLastMessageAtDesc(
            shopId, customerUserId, ChatConversation.STATUS_OPEN
        ).map(this::toDomain);
    }

    @Override
    public List<ChatConversation> findAllByShopId(UUID shopId, String filter) {
        String f = filter != null ? filter.trim().toUpperCase(Locale.ROOT) : "ALL";
        return repo.findAllByShopIdOrderByLastMessageAtDesc(shopId).stream()
            .filter(e -> switch (f) {
                case "UNREAD" -> e.getUnreadForShop() > 0;
                case "HANDOFF" -> e.getAiMode() == ChatAiMode.HUMAN_HANDOFF;
                case "AI_ACTIVE" -> e.getAiMode() == ChatAiMode.AI_ACTIVE;
                default -> true;
            })
            .map(this::toDomain)
            .toList();
    }

    @Override
    public int countUnreadForShop(UUID shopId) {
        Integer total = repo.sumUnreadForShop(shopId);
        return total != null ? total : 0;
    }

    private ChatConversation toDomain(ChatConversationEntity e) {
        return new ChatConversation(
            e.getId(), e.getShopId(), e.getCustomerUserId(), e.getCustomerProfileId(),
            e.getVisitorTokenHash(), e.getGuestName(), e.getGuestPhone(), e.getStatus(),
            e.getAiMode(), e.getAiSummary(), e.getAiTurnsUsed(), e.getAiInflightUntil(), e.getLastMessagePreview(),
            e.getLastMessageAt(), e.getUnreadForShop(), e.getUnreadForCustomer(),
            e.getCreatedAt(), e.getUpdatedAt()
        );
    }
}
