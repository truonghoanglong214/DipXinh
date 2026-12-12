package com.dipxinh.catalog.internal.application.service;

import com.dipxinh.catalog.internal.application.port.out.CategoryRepository;
import com.dipxinh.catalog.internal.domain.Category;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CategoryService {

    private final TenantGuard tenantGuard;
    private final CategoryRepository categoryRepository;

    public CategoryService(TenantGuard tenantGuard, CategoryRepository categoryRepository) {
        this.tenantGuard = tenantGuard;
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public List<Category> listByShop(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        return categoryRepository.findAllByShopId(shopId);
    }

    @Transactional(readOnly = true)
    public List<Category> listPublicByShop(UUID shopId) {
        return categoryRepository.findAllByShopId(shopId);
    }

    @Transactional
    public Category create(UUID shopId, UUID actorUserId, UUID parentId, String name) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        validateParent(shopId, null, parentId);
        return categoryRepository.save(new Category(null, shopId, parentId, name.trim()));
    }

    @Transactional
    public Category update(UUID shopId, UUID categoryId, UUID actorUserId, UUID parentId, String name) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        Category existing = categoryRepository.findByShopIdAndId(shopId, categoryId)
            .orElseThrow(() -> new ResourceNotFoundException("CATEGORY_NOT_FOUND", "Không tìm thấy danh mục"));
        validateParent(shopId, existing.id(), parentId);
        return categoryRepository.save(new Category(existing.id(), shopId, parentId, name.trim()));
    }

    @Transactional
    public void delete(UUID shopId, UUID categoryId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        Category existing = categoryRepository.findByShopIdAndId(shopId, categoryId)
            .orElseThrow(() -> new ResourceNotFoundException("CATEGORY_NOT_FOUND", "Không tìm thấy danh mục"));
        categoryRepository.deleteById(existing.id());
    }

    private void validateParent(UUID shopId, UUID selfId, UUID parentId) {
        if (parentId == null) {
            return;
        }
        if (selfId != null && selfId.equals(parentId)) {
            throw new BusinessRuleException("INVALID_PARENT_CATEGORY", "Danh mục không thể là danh mục cha của chính nó");
        }
        if (!categoryRepository.existsByShopIdAndId(shopId, parentId)) {
            throw new ResourceNotFoundException("PARENT_CATEGORY_NOT_FOUND", "Không tìm thấy danh mục cha trong cửa hàng");
        }
    }
}
