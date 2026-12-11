package com.dipxinh.catalog.internal.infrastructure.repository;

import com.dipxinh.catalog.internal.infrastructure.entity.CategoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataCategoryRepository extends JpaRepository<CategoryEntity, UUID> {
    Optional<CategoryEntity> findByShopIdAndId(UUID shopId, UUID id);
    List<CategoryEntity> findAllByShopIdOrderByNameAsc(UUID shopId);
    boolean existsByShopIdAndId(UUID shopId, UUID id);
}
