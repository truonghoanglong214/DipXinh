package com.dipxinh.support.internal.infrastructure.entity;

import com.dipxinh.support.internal.domain.AiTriageStatus;
import com.dipxinh.support.internal.domain.TicketCategory;
import com.dipxinh.support.internal.domain.TicketPriority;
import com.dipxinh.support.internal.domain.TicketStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "support_tickets")
public class SupportTicketEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_code", nullable = false, unique = true, length = 32)
    private String ticketCode;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "created_by_user_id", nullable = false)
    private UUID createdByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private TicketCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 16)
    private TicketPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private TicketStatus status;

    @Column(name = "subject", nullable = false, length = 200)
    private String subject;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "page_url", length = 500)
    private String pageUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachments", nullable = false, columnDefinition = "jsonb")
    private String attachments = "[]";

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_triage_status", nullable = false, length = 20)
    private AiTriageStatus aiTriageStatus;

    @Column(name = "ai_triage_attempts", nullable = false)
    private int aiTriageAttempts;

    @Column(name = "ai_triage_next_attempt_at", nullable = false)
    private Instant aiTriageNextAttemptAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ai_triage_result", columnDefinition = "jsonb")
    private String aiTriageResult;

    @Column(name = "assigned_admin_user_id")
    private UUID assignedAdminUserId;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SupportTicketEntity() {}

    public SupportTicketEntity(
        UUID id,
        String ticketCode,
        UUID shopId,
        UUID createdByUserId,
        TicketCategory category,
        TicketPriority priority,
        TicketStatus status,
        String subject,
        String description,
        String pageUrl,
        String attachments,
        AiTriageStatus aiTriageStatus,
        int aiTriageAttempts,
        Instant aiTriageNextAttemptAt,
        String aiTriageResult,
        UUID assignedAdminUserId,
        Instant resolvedAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.id = id;
        this.ticketCode = ticketCode;
        this.shopId = shopId;
        this.createdByUserId = createdByUserId;
        this.category = category;
        this.priority = priority;
        this.status = status;
        this.subject = subject;
        this.description = description;
        this.pageUrl = pageUrl;
        this.attachments = attachments != null ? attachments : "[]";
        this.aiTriageStatus = aiTriageStatus;
        this.aiTriageAttempts = aiTriageAttempts;
        this.aiTriageNextAttemptAt = aiTriageNextAttemptAt;
        this.aiTriageResult = aiTriageResult;
        this.assignedAdminUserId = assignedAdminUserId;
        this.resolvedAt = resolvedAt;
        this.closedAt = closedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public String getTicketCode() { return ticketCode; }
    public UUID getShopId() { return shopId; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public TicketCategory getCategory() { return category; }
    public TicketPriority getPriority() { return priority; }
    public TicketStatus getStatus() { return status; }
    public String getSubject() { return subject; }
    public String getDescription() { return description; }
    public String getPageUrl() { return pageUrl; }
    public String getAttachments() { return attachments; }
    public AiTriageStatus getAiTriageStatus() { return aiTriageStatus; }
    public int getAiTriageAttempts() { return aiTriageAttempts; }
    public Instant getAiTriageNextAttemptAt() { return aiTriageNextAttemptAt; }
    public String getAiTriageResult() { return aiTriageResult; }
    public UUID getAssignedAdminUserId() { return assignedAdminUserId; }
    public Instant getResolvedAt() { return resolvedAt; }
    public Instant getClosedAt() { return closedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
