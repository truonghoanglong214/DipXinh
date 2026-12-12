package com.dipxinh.identity.internal.application.port.out;

import com.dipxinh.identity.internal.domain.ShopRole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopRoleRepository {
    ShopRole save(ShopRole role);
    Optional<ShopRole> findById(UUID id);
    Optional<ShopRole> findByShopIdAndCode(UUID shopId, String code);
    List<ShopRole> findAllByShopId(UUID shopId);
    List<ShopRole> findAllByIds(Collection<UUID> ids);
}
