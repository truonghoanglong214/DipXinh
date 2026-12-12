package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.application.port.out.ShopMembershipRepository;
import com.dipxinh.identity.internal.domain.ShopMembership;
import com.dipxinh.identity.internal.infrastructure.entity.ShopMembershipEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaShopMembershipRepositoryAdapter implements ShopMembershipRepository {

    private final SpringDataShopMembershipRepository springDataRepo;

    public JpaShopMembershipRepositoryAdapter(SpringDataShopMembershipRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public ShopMembership save(ShopMembership membership) {
        ShopMembershipEntity entity;
        if (membership.id() == null) {
            entity = new ShopMembershipEntity(
                membership.shopId(),
                membership.userId(),
                membership.roleId(),
                membership.status(),
                membership.joinedAt()
            );
        } else {
            entity = springDataRepo.findById(membership.id())
                .orElseThrow(() -> new IllegalStateException("Shop membership not found: " + membership.id()));
            entity.updateRoleId(membership.roleId());
            entity.updateStatus(membership.status());
        }
        return toDomain(springDataRepo.save(entity));
    }

    @Override
    public Optional<ShopMembership> findById(UUID id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public List<ShopMembership> findAllByUserIdAndStatus(UUID userId, String status) {
        return springDataRepo.findAllByUserIdAndStatus(userId, status).stream()
            .map(this::toDomain)
            .toList();
    }

    @Override
    public List<ShopMembership> findAllByShopId(UUID shopId) {
        return springDataRepo.findAllByShopId(shopId).stream()
            .map(this::toDomain)
            .toList();
    }

    @Override
    public Optional<ShopMembership> findByShopIdAndUserId(UUID shopId, UUID userId) {
        return springDataRepo.findByShopIdAndUserId(shopId, userId).map(this::toDomain);
    }

    @Override
    public long countByShopIdAndStatus(UUID shopId, String status) {
        return springDataRepo.countByShopIdAndStatus(shopId, status);
    }

    private ShopMembership toDomain(ShopMembershipEntity entity) {
        return new ShopMembership(
            entity.getId(),
            entity.getShopId(),
            entity.getUserId(),
            entity.getRoleId(),
            entity.getStatus(),
            entity.getJoinedAt()
        );
    }
}
