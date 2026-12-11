package com.dipxinh.identity.internal.infrastructure.repository;

import com.dipxinh.identity.internal.application.port.out.ShopInvitationRepository;
import com.dipxinh.identity.internal.domain.ShopInvitation;
import com.dipxinh.identity.internal.infrastructure.entity.ShopInvitationEntity;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaShopInvitationRepositoryAdapter implements ShopInvitationRepository {

    private final SpringDataShopInvitationRepository springDataRepo;

    public JpaShopInvitationRepositoryAdapter(SpringDataShopInvitationRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public ShopInvitation save(ShopInvitation invitation) {
        ShopInvitationEntity entity;
        if (invitation.id() == null) {
            entity = new ShopInvitationEntity(
                invitation.shopId(),
                invitation.email(),
                invitation.roleCode(),
                invitation.tokenHash(),
                invitation.status(),
                invitation.invitedBy(),
                invitation.expiresAt(),
                invitation.createdAt()
            );
        } else {
            entity = springDataRepo.findById(invitation.id())
                .orElseThrow(() -> new IllegalStateException("Shop invitation not found: " + invitation.id()));
            entity.updateStatus(invitation.status(), invitation.acceptedAt());
        }
        return toDomain(springDataRepo.save(entity));
    }

    @Override
    public Optional<ShopInvitation> findById(UUID id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<ShopInvitation> findByTokenHash(String tokenHash) {
        return springDataRepo.findByTokenHash(tokenHash).map(this::toDomain);
    }

    @Override
    public List<ShopInvitation> findAllByShopIdOrderByCreatedAtDesc(UUID shopId) {
        return springDataRepo.findAllByShopIdOrderByCreatedAtDesc(shopId).stream()
            .map(this::toDomain)
            .toList();
    }

    @Override
    public boolean existsPendingByShopIdAndEmail(UUID shopId, String email, Instant now) {
        return springDataRepo.existsPendingActiveByShopIdAndEmail(shopId, email, now);
    }

    @Override
    public long countPendingActiveByShopId(UUID shopId, Instant now) {
        return springDataRepo.countPendingActiveByShopId(shopId, now);
    }

    private ShopInvitation toDomain(ShopInvitationEntity entity) {
        return new ShopInvitation(
            entity.getId(),
            entity.getShopId(),
            entity.getEmail(),
            entity.getRoleCode(),
            entity.getTokenHash(),
            entity.getStatus(),
            entity.getInvitedBy(),
            entity.getExpiresAt(),
            entity.getAcceptedAt(),
            entity.getCreatedAt()
        );
    }
}
