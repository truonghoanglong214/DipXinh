package com.dipxinh.identity.internal.infrastructure.entity;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "shop_roles")
public class ShopRoleEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    protected ShopRoleEntity() {}

    public ShopRoleEntity(UUID shopId, String code, String displayName) {
        this.shopId = shopId;
        this.code = code;
        this.displayName = displayName;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public String getCode() { return code; }
    public String getDisplayName() { return displayName; }
}
