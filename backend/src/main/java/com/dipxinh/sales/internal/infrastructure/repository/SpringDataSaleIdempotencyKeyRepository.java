package com.dipxinh.sales.internal.infrastructure.repository;

import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataSaleIdempotencyKeyRepository extends JpaRepository<SaleIdempotencyKeyEntity, SaleIdempotencyKeyId> {
}
