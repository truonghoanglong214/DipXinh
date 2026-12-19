package com.dipxinh.support.internal.infrastructure.entity;

import com.dipxinh.support.internal.domain.ChatSenderType;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_messages")
public class ChatMessageEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender_type", nullable = false, length = 20)
    private ChatSenderType senderType;

    @Column(name = "sender_user_id")
    private UUID senderUserId;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachments", nullable = false, columnDefinition = "jsonb")
    private String attachments = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "structured_cards", nullable = false, columnDefinition = "jsonb")
    private String structuredCards = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", nullable = false, columnDefinition = "jsonb")
    private String metadata = "{}";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ChatMessageEntity() {}

    public ChatMessageEntity(
        UUID id,
        UUID conversationId,
        UUID shopId,
        ChatSenderType senderType,
        UUID senderUserId,
        String body,
        String attachments,
        String structuredCards,
        String metadata,
        Instant createdAt
    ) {
        this.id = id;
        this.conversationId = conversationId;
        this.shopId = shopId;
        this.senderType = senderType;
        this.senderUserId = senderUserId;
        this.body = body;
        this.attachments = attachments != null ? attachments : "[]";
        this.structuredCards = structuredCards != null ? structuredCards : "[]";
        this.metadata = metadata != null ? metadata : "{}";
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getConversationId() { return conversationId; }
    public UUID getShopId() { return shopId; }
    public ChatSenderType getSenderType() { return senderType; }
    public UUID getSenderUserId() { return senderUserId; }
    public String getBody() { return body; }
    public String getAttachments() { return attachments; }
    public String getStructuredCards() { return structuredCards; }
    public String getMetadata() { return metadata; }
    public Instant getCreatedAt() { return createdAt; }
}
