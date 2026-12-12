package com.dipxinh.identity.internal.infrastructure.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;

import java.sql.Types;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shop_invitations")
public class ShopInvitationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "role_code", nullable = false, length = 40)
    private String roleCode;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "token_hash", nullable = false, unique = true, length = 64, columnDefinition = "char(64)")
    private String tokenHash;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "invited_by", nullable = false)
    private UUID invitedBy;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShopInvitationEntity() {}

    public ShopInvitationEntity(
        UUID shopId,
        String email,
        String roleCode,
        String tokenHash,
        String status,
        UUID invitedBy,
        Instant expiresAt,
        Instant createdAt
    ) {
        this.shopId = shopId;
        this.email = email;
        this.roleCode = roleCode;
        this.tokenHash = tokenHash;
        this.status = status != null ? status : "PENDING";
        this.invitedBy = invitedBy;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public void updateStatus(String status, Instant acceptedAt) {
        this.status = status;
        this.acceptedAt = acceptedAt;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public String getEmail() { return email; }
    public String getRoleCode() { return roleCode; }
    public String getTokenHash() { return tokenHash; }
    public String getStatus() { return status; }
    public UUID getInvitedBy() { return invitedBy; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
