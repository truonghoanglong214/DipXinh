package com.dipxinh.operations.internal.infrastructure.repository;

import com.dipxinh.operations.internal.infrastructure.entity.FittingPolicyEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataFittingPolicyRepository extends JpaRepository<FittingPolicyEntity, UUID> {

    @Modifying
    @Query(value = """
        INSERT INTO fitting_policies (shop_id, slot_minutes, capacity, buffer_minutes, schedule_rules)
        VALUES (:shopId, 30, 2, 0, '{}'::jsonb)
        ON CONFLICT (shop_id) DO NOTHING
        """, nativeQuery = true)
    void ensureDefaultExists(@Param("shopId") UUID shopId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM FittingPolicyEntity p WHERE p.shopId = :shopId")
    Optional<FittingPolicyEntity> findForUpdate(@Param("shopId") UUID shopId);
}
