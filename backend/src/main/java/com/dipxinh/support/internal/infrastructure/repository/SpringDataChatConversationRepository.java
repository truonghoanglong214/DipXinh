package com.dipxinh.support.internal.infrastructure.repository;

import com.dipxinh.support.internal.infrastructure.entity.ChatConversationEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataChatConversationRepository extends JpaRepository<ChatConversationEntity, UUID> {
    Optional<ChatConversationEntity> findByShopIdAndId(UUID shopId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChatConversationEntity c WHERE c.shopId = :shopId AND c.id = :id")
    Optional<ChatConversationEntity> findForUpdateByShopIdAndId(@Param("shopId") UUID shopId, @Param("id") UUID id);

    Optional<ChatConversationEntity> findFirstByShopIdAndCustomerUserIdAndStatusOrderByLastMessageAtDesc(
        UUID shopId, UUID customerUserId, String status
    );

    List<ChatConversationEntity> findAllByShopIdOrderByLastMessageAtDesc(UUID shopId);

    @Query("SELECT COALESCE(SUM(c.unreadForShop), 0) FROM ChatConversationEntity c WHERE c.shopId = :shopId")
    Integer sumUnreadForShop(@Param("shopId") UUID shopId);
}
