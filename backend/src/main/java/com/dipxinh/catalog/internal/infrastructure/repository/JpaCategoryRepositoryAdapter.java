package com.dipxinh.catalog.internal.infrastructure.repository;

import com.dipxinh.catalog.internal.application.port.out.CategoryRepository;
import com.dipxinh.catalog.internal.domain.Category;
import com.dipxinh.catalog.internal.infrastructure.entity.CategoryEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaCategoryRepositoryAdapter implements CategoryRepository {

    private final SpringDataCategoryRepository repository;

    public JpaCategoryRepositoryAdapter(SpringDataCategoryRepository repository) {
        this.repository = repository;
    }

    @Override
    public Category save(Category category) {
        CategoryEntity entity;
        if (category.id() != null && repository.existsById(category.id())) {
            entity = repository.findById(category.id()).orElseThrow();
            entity.update(category.name(), category.parentId());
        } else {
            entity = new CategoryEntity(category.shopId(), category.parentId(), category.name());
        }
        return toDomain(repository.save(entity));
    }

    @Override
    public Optional<Category> findByShopIdAndId(UUID shopId, UUID id) {
        return repository.findByShopIdAndId(shopId, id).map(this::toDomain);
    }

    @Override
    public List<Category> findAllByShopId(UUID shopId) {
        return repository.findAllByShopIdOrderByNameAsc(shopId).stream()
            .map(this::toDomain)
            .toList();
    }

    @Override
    public boolean existsByShopIdAndId(UUID shopId, UUID id) {
        return repository.existsByShopIdAndId(shopId, id);
    }

    @Override
    public void deleteById(UUID id) {
        repository.deleteById(id);
    }

    private Category toDomain(CategoryEntity entity) {
        return new Category(
            entity.getId(),
            entity.getShopId(),
            entity.getParentId(),
            entity.getName()
        );
    }
}
