package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.PublicSaleTrackRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class SaleOrderQueryService {

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SaleOrderSupport support;

    public SaleOrderQueryService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CustomerDirectoryApi customerDirectoryApi,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SaleOrderSupport support
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.customerDirectoryApi = customerDirectoryApi;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public SaleOrderResponse trackPublicOrder(String slug, PublicSaleTrackRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shop.id(), request.publicCode().trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        support.verifyPublicOrderAccess(order, customer, request.customerPhone(), request.trackingToken());
        return support.toResponse(order, itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()), customer, shop, null);
    }

    @Transactional(readOnly = true)
    public List<SaleOrderResponse> listShopOrders(
        UUID shopId, UUID actorUserId, String statusFilter, String search,
        UUID customerId, Integer page, Integer size
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        List<SaleOrderEntity> orders;
        if (statusFilter != null && !statusFilter.isBlank()) {
            SaleOrderStatus status;
            try {
                status = SaleOrderStatus.valueOf(statusFilter.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new BusinessRuleException("INVALID_SALE_STATUS", "Trạng thái đơn mua không hợp lệ: " + statusFilter);
            }
            orders = orderRepo.findAllByShopIdAndStatusOrderByCreatedAtDesc(shopId, status);
        } else {
            orders = orderRepo.findAllByShopIdOrderByCreatedAtDesc(shopId);
        }
        if (customerId != null) {
            orders = orders.stream().filter(o -> customerId.equals(o.getCustomerId())).toList();
        }

        List<SaleOrderResponse> responses = mapOrders(orders, Map.of(shopId, shop));
        if (search != null && !search.isBlank()) {
            String q = search.trim().toLowerCase(Locale.ROOT);
            responses = responses.stream()
                .filter(o -> o.publicCode().toLowerCase(Locale.ROOT).contains(q)
                    || (o.customer() != null && o.customer().name() != null && o.customer().name().toLowerCase(Locale.ROOT).contains(q))
                    || (o.customer() != null && o.customer().phone() != null && o.customer().phone().toLowerCase(Locale.ROOT).contains(q)))
                .toList();
        }
        if (page != null || size != null) {
            int safePage = page != null ? Math.max(0, page) : 0;
            int safeSize = size != null ? Math.max(1, Math.min(size, 200)) : 50;
            int fromIdx = safePage * safeSize;
            if (fromIdx >= responses.size()) {
                return List.of();
            }
            return responses.subList(fromIdx, Math.min(fromIdx + safeSize, responses.size()));
        }
        return responses;
    }

    @Transactional(readOnly = true)
    public SaleOrderResponse getShopOrder(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));
        return support.loadSingleResponse(order, shop);
    }

    @Transactional(readOnly = true)
    public List<SaleOrderResponse> listMyOrders(UUID userId) {
        List<UUID> customerIds = customerDirectoryApi.findCustomerIdsByUserId(userId);
        if (customerIds.isEmpty()) {
            return List.of();
        }
        List<SaleOrderEntity> orders = orderRepo.findAllByCustomerIdInOrderByCreatedAtDesc(customerIds);
        return mapOrders(orders, new HashMap<>());
    }

    @Transactional(readOnly = true)
    public SaleOrderResponse getMyOrder(UUID orderId, UUID userId) {
        SaleOrderEntity order = orderRepo.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        if (!Objects.equals(customer.userId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền xem đơn mua này");
        }
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(order.getShopId()).orElse(null);
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return support.toResponse(order, items, customer, shop);
    }

    private List<SaleOrderResponse> mapOrders(
        List<SaleOrderEntity> orders,
        Map<UUID, ShopDirectory.ShopOperationalInfo> shopCache
    ) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<UUID> orderIds = orders.stream().map(SaleOrderEntity::getId).toList();
        List<UUID> customerIds = orders.stream().map(SaleOrderEntity::getCustomerId).distinct().toList();

        Map<UUID, List<SaleOrderItemEntity>> itemsByOrder = itemRepo.findAllByOrderIdIn(orderIds).stream()
            .collect(Collectors.groupingBy(SaleOrderItemEntity::getOrderId));
        Map<UUID, CustomerDirectoryApi.CustomerInfo> customers = customerDirectoryApi.findAllByIds(customerIds);
        Map<UUID, ShopDirectory.ShopOperationalInfo> shops = new HashMap<>(shopCache);

        return orders.stream()
            .map(o -> {
                ShopDirectory.ShopOperationalInfo s = shops.computeIfAbsent(
                    o.getShopId(),
                    id -> shopDirectory.findOperationalInfoByShopId(id).orElse(null)
                );
                return support.toResponse(
                    o, itemsByOrder.getOrDefault(o.getId(), List.of()), customers.get(o.getCustomerId()), s
                );
            })
            .toList();
    }
}
