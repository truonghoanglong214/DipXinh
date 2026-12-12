package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.infrastructure.entity.ShopRoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataShopRoleRepository extends
    JpaRepository<ShopRoleEntity, UUID> {
    Optional<ShopRoleEntity> findByShopIdAndCode(UUID shopId, String code);
    List<ShopRoleEntity> findAllByShopId(UUID shopId);
}
