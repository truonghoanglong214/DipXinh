package com.dipxinh.booking.internal.infrastructure.repository;

import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyEntity;
import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataOrderIdempotencyKeyRepository extends JpaRepository<OrderIdempotencyKeyEntity, OrderIdempotencyKeyId> {
}
