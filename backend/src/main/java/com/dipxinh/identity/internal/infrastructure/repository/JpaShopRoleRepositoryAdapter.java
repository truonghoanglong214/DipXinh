package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.application.port.out.ShopRoleRepository;
import com.dipxinh.identity.internal.domain.ShopRole;
import com.dipxinh.identity.internal.infrastructure.entity.ShopRoleEntity;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaShopRoleRepositoryAdapter implements ShopRoleRepository {

    private final SpringDataShopRoleRepository springDataRepo;

    public JpaShopRoleRepositoryAdapter(SpringDataShopRoleRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public ShopRole save(ShopRole role) {
        ShopRoleEntity entity = new ShopRoleEntity(
            role.shopId(),
            role.code(),
            role.displayName()
        );
        return toDomain(springDataRepo.save(entity));
    }

    @Override
    public Optional<ShopRole> findById(UUID id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<ShopRole> findByShopIdAndCode(UUID shopId, String code) {
        return springDataRepo.findByShopIdAndCode(shopId, code).map(this::toDomain);
    }

    @Override
    public List<ShopRole> findAllByShopId(UUID shopId) {
        return springDataRepo.findAllByShopId(shopId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<ShopRole> findAllByIds(Collection<UUID> ids) {
        return springDataRepo.findAllById(ids).stream().map(this::toDomain).toList();
    }

    private ShopRole toDomain(ShopRoleEntity entity) {
        return new ShopRole(
            entity.getId(),
            entity.getShopId(),
            entity.getCode(),
            entity.getDisplayName()
        );
    }
}
