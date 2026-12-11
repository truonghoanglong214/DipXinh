package com.dipxinh.identity.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shop_memberships")
public class ShopMembershipEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "role_id", nullable = false)
    private UUID roleId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "joined_at")
    private Instant joinedAt;

    protected ShopMembershipEntity() {}

    public ShopMembershipEntity(UUID shopId, UUID userId, UUID roleId, String
        status, Instant joinedAt) {
        this.shopId = shopId;
        this.userId = userId;
        this.roleId = roleId;
        this.status = status != null ? status : "ACTIVE";
        this.joinedAt = joinedAt;
    }

    public void updateStatus(String status) {
        this.status = status;
    }

    public void updateRoleId(UUID roleId) {
        this.roleId = roleId;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getUserId() { return userId; }
    public UUID getRoleId() { return roleId; }
    public String getStatus() { return status; }
    public Instant getJoinedAt() { return joinedAt; }
}
