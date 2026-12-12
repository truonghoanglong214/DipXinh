package com.dipxinh.catalog.internal.application.port.out;

import com.dipxinh.catalog.internal.domain.Category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {
    Category save(Category category);
    Optional<Category> findByShopIdAndId(UUID shopId, UUID id);
    List<Category> findAllByShopId(UUID shopId);
    boolean existsByShopIdAndId(UUID shopId, UUID id);
    void deleteById(UUID id);
}
