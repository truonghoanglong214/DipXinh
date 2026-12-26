package com.dipxinh.support.internal.infrastructure.entity;

import com.dipxinh.support.internal.domain.ChatAiMode;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_conversations")
public class ChatConversationEntity {

    @Id
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "customer_user_id")
    private UUID customerUserId;

    @Column(name = "customer_profile_id")
    private UUID customerProfileId;

    @Column(name = "visitor_token_hash", length = 64)
    private String visitorTokenHash;

    @Column(name = "guest_name", length = 120)
    private String guestName;

    @Column(name = "guest_phone", length = 32)
    private String guestPhone;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "OPEN";

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_mode", nullable = false, length = 20)
    private ChatAiMode aiMode = ChatAiMode.AI_ACTIVE;

    @Column(name = "ai_summary", columnDefinition = "text")
    private String aiSummary;

    @Column(name = "ai_turns_used", nullable = false)
    private int aiTurnsUsed;

    @Column(name = "ai_inflight_until")
    private Instant aiInflightUntil;

    @Column(name = "last_message_preview", length = 300)
    private String lastMessagePreview;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    @Column(name = "unread_for_shop", nullable = false)
    private int unreadForShop;

    @Column(name = "unread_for_customer", nullable = false)
    private int unreadForCustomer;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChatConversationEntity() {}

    public ChatConversationEntity(
        UUID id,
        UUID shopId,
        UUID customerUserId,
        UUID customerProfileId,
        String visitorTokenHash,
        String guestName,
        String guestPhone,
        String status,
        ChatAiMode aiMode,
        String aiSummary,
        int aiTurnsUsed,
        Instant aiInflightUntil,
        String lastMessagePreview,
        Instant lastMessageAt,
        int unreadForShop,
        int unreadForCustomer,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.id = id;
        this.shopId = shopId;
        this.customerUserId = customerUserId;
        this.customerProfileId = customerProfileId;
        this.visitorTokenHash = visitorTokenHash;
        this.guestName = guestName;
        this.guestPhone = guestPhone;
        this.status = status;
        this.aiMode = aiMode;
        this.aiSummary = aiSummary;
        this.aiTurnsUsed = aiTurnsUsed;
        this.aiInflightUntil = aiInflightUntil;
        this.lastMessagePreview = lastMessagePreview;
        this.lastMessageAt = lastMessageAt;
        this.unreadForShop = unreadForShop;
        this.unreadForCustomer = unreadForCustomer;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getCustomerUserId() { return customerUserId; }
    public UUID getCustomerProfileId() { return customerProfileId; }
    public String getVisitorTokenHash() { return visitorTokenHash; }
    public String getGuestName() { return guestName; }
    public String getGuestPhone() { return guestPhone; }
    public String getStatus() { return status; }
    public ChatAiMode getAiMode() { return aiMode; }
    public String getAiSummary() { return aiSummary; }
    public int getAiTurnsUsed() { return aiTurnsUsed; }
    public Instant getAiInflightUntil() { return aiInflightUntil; }
    public String getLastMessagePreview() { return lastMessagePreview; }
    public Instant getLastMessageAt() { return lastMessageAt; }
    public int getUnreadForShop() { return unreadForShop; }
    public int getUnreadForCustomer() { return unreadForCustomer; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
