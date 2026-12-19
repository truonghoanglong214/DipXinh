package com.dipxinh.support.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "support_ticket_messages")
public class SupportTicketMessageEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;

    @Column(name = "sender_user_id", nullable = false)
    private UUID senderUserId;

    @Column(name = "sender_role", nullable = false, length = 24)
    private String senderRole;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachments", nullable = false, columnDefinition = "jsonb")
    private String attachments = "[]";

    @Column(name = "is_internal_note", nullable = false)
    private boolean internalNote;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SupportTicketMessageEntity() {}

    public SupportTicketMessageEntity(
        UUID id,
        UUID ticketId,
        UUID senderUserId,
        String senderRole,
        String body,
        String attachments,
        boolean internalNote,
        Instant createdAt
    ) {
        this.id = id;
        this.ticketId = ticketId;
        this.senderUserId = senderUserId;
        this.senderRole = senderRole;
        this.body = body;
        this.attachments = attachments != null ? attachments : "[]";
        this.internalNote = internalNote;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTicketId() { return ticketId; }
    public UUID getSenderUserId() { return senderUserId; }
    public String getSenderRole() { return senderRole; }
    public String getBody() { return body; }
    public String getAttachments() { return attachments; }
    public boolean isInternalNote() { return internalNote; }
    public Instant getCreatedAt() { return createdAt; }
}
