package com.dipxinh.booking.internal.infrastructure.repository;

import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataCustomerProfileRepository extends JpaRepository<CustomerProfileEntity, UUID> {

    Optional<CustomerProfileEntity> findByShopIdAndUserId(UUID shopId, UUID userId);

    Optional<CustomerProfileEntity> findFirstByShopIdAndContactPhone(UUID shopId, String contactPhone);

    Optional<CustomerProfileEntity> findFirstByShopIdAndNormalizedPhone(UUID shopId, String normalizedPhone);

    Optional<CustomerProfileEntity> findFirstByShopIdAndNormalizedPhoneAndUserIdIsNull(
        UUID shopId,
        String normalizedPhone
    );

    List<CustomerProfileEntity> findAllByUserId(UUID userId);

    @Query("""
        SELECT c FROM CustomerProfileEntity c
        WHERE c.shopId = :shopId
          AND (
            :q = ''
            OR LOWER(c.contactName) LIKE LOWER(CONCAT('%', :q, '%'))
            OR LOWER(COALESCE(c.contactPhone, '')) LIKE LOWER(CONCAT('%', :q, '%'))
            OR LOWER(COALESCE(c.contactEmail, '')) LIKE LOWER(CONCAT('%', :q, '%'))
          )
        ORDER BY c.contactName ASC
        """)
    List<CustomerProfileEntity> searchByShopId(@Param("shopId") UUID shopId, @Param("q") String q);
}
