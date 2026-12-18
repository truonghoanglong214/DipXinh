package com.dipxinh.operations.internal.infrastructure.repository;

import com.dipxinh.operations.internal.domain.FittingAppointmentStatus;
import com.dipxinh.operations.internal.infrastructure.entity.FittingAppointmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataFittingAppointmentRepository extends JpaRepository<FittingAppointmentEntity, UUID> {

    Optional<FittingAppointmentEntity> findByShopIdAndId(UUID shopId, UUID id);

    @Query("""
        SELECT a FROM FittingAppointmentEntity a
        WHERE a.shopId = :shopId
          AND a.status IN :statuses
          AND a.startsAt < :rangeEnd
          AND a.endsAt > :rangeStart
        ORDER BY a.startsAt ASC
        """)
    List<FittingAppointmentEntity> findOverlappingByStatuses(
        @Param("shopId") UUID shopId,
        @Param("statuses") Collection<FittingAppointmentStatus> statuses,
        @Param("rangeStart") Instant rangeStart,
        @Param("rangeEnd") Instant rangeEnd
    );

    @Query("""
        SELECT a FROM FittingAppointmentEntity a
        WHERE a.shopId = :shopId
          AND a.startsAt >= :rangeStart
          AND a.startsAt < :rangeEnd
        ORDER BY a.startsAt ASC
        """)
    List<FittingAppointmentEntity> findAllByShopIdAndDayRange(
        @Param("shopId") UUID shopId,
        @Param("rangeStart") Instant rangeStart,
        @Param("rangeEnd") Instant rangeEnd
    );

    List<FittingAppointmentEntity> findAllByShopIdOrderByStartsAtAsc(UUID shopId);

    long countByShopIdAndCustomerIdAndStatusInAndEndsAtAfter(
        UUID shopId,
        UUID customerId,
        Collection<FittingAppointmentStatus> statuses,
        Instant now
    );
}
