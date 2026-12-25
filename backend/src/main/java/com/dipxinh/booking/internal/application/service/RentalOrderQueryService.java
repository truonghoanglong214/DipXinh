package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.booking.internal.web.dto.PublicTrackOrderRequest;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RentalOrderQueryService {

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final RentalStockApi rentalStockApi;
    private final SpringDataCustomerProfileRepository customerRepo;
    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final RentalOrderSupport support;
    private final Clock clock;

    public RentalOrderQueryService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        RentalStockApi rentalStockApi,
        SpringDataCustomerProfileRepository customerRepo,
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        RentalOrderSupport support,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.rentalStockApi = rentalStockApi;
        this.customerRepo = customerRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.support = support;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RentalOrderResponse trackPublicOrder(String shopSlug, PublicTrackOrderRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shop.id(), request.publicCode().trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        support.verifyPublicOrderAccess(order, customer, request.customerPhone(), request.trackingToken());
        return support.toResponse(order, customer, shop);
    }

    @Transactional(readOnly = true)
    public List<RentalOrderResponse> listShopOrders(
        UUID shopId, UUID actorUserId, String statusFilter, String search,
        UUID customerId, Integer page, Integer size
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        List<RentalOrderEntity> orders;
        if (statusFilter != null && !statusFilter.isBlank()) {
            RentalOrderStatus parsedStatus = RentalOrderSupport.parseStatus(statusFilter);
            orders = orderRepo.findAllByShopIdAndStatusOrderByCreatedAtDesc(shopId, parsedStatus);
        } else {
            orders = orderRepo.findAllByShopIdOrderByCreatedAtDesc(shopId);
        }
        if (customerId != null) {
            orders = orders.stream().filter(o -> customerId.equals(o.getCustomerId())).toList();
        }

        List<RentalOrderResponse> mapped = mapOrdersWithRelations(orders, shop, search);
        if (page != null || size != null) {
            int safePage = page != null ? Math.max(0, page) : 0;
            int safeSize = size != null ? Math.max(1, Math.min(size, 200)) : 50;
            int fromIdx = safePage * safeSize;
            if (fromIdx >= mapped.size()) {
                return List.of();
            }
            return mapped.subList(fromIdx, Math.min(fromIdx + safeSize, mapped.size()));
        }
        return mapped;
    }

    @Transactional(readOnly = true)
    public RentalOrderResponse getShopOrderDetail(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = orderRepo.findByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        return support.toResponse(order, support.loadCustomer(order.getCustomerId()), shop);
    }

    @Transactional(readOnly = true)
    public List<RentalOrderResponse> listMyOrders(UUID userId) {
        List<CustomerProfileEntity> profiles = customerRepo.findAllByUserId(userId);
        if (profiles.isEmpty()) {
            return List.of();
        }
        Map<UUID, CustomerProfileEntity> customerById = profiles.stream()
            .collect(Collectors.toMap(CustomerProfileEntity::getId, p -> p));
        List<UUID> customerIds = profiles.stream().map(CustomerProfileEntity::getId).toList();
        List<RentalOrderEntity> orders = orderRepo.findAllByCustomerIdInOrderByCreatedAtDesc(customerIds);
        if (orders.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<RentalOrderItemEntity>> itemsByOrder = itemRepo.findAllByOrderIdIn(
            orders.stream().map(RentalOrderEntity::getId).toList()
        ).stream().collect(Collectors.groupingBy(RentalOrderItemEntity::getOrderId));

        Map<UUID, ShopDirectory.ShopOperationalInfo> shopCache = new HashMap<>();
        Instant now = Instant.now(clock);

        return orders.stream()
            .map(order -> {
                ShopDirectory.ShopOperationalInfo shop = shopCache.computeIfAbsent(
                    order.getShopId(),
                    sid -> shopDirectory.findOperationalInfoByShopId(sid).orElse(null)
                );
                List<RentalOrderItemEntity> items = itemsByOrder.getOrDefault(order.getId(), List.of());
                return support.buildResponse(order, customerById.get(order.getCustomerId()), items, shop, now, null, null);
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public RentalOrderResponse getMyOrderDetail(UUID orderId, UUID userId) {
        RentalOrderEntity order = orderRepo.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền xem đơn thuê này");
        }
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(order.getShopId()).orElse(null);
        return support.toResponse(order, customer, shop);
    }

    private List<RentalOrderResponse> mapOrdersWithRelations(
        List<RentalOrderEntity> orders,
        ShopDirectory.ShopOperationalInfo shop,
        String search
    ) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<UUID> customerIds = orders.stream().map(RentalOrderEntity::getCustomerId).distinct().toList();
        Map<UUID, CustomerProfileEntity> customerById = customerRepo.findAllById(customerIds).stream()
            .collect(Collectors.toMap(CustomerProfileEntity::getId, c -> c));

        List<UUID> orderIds = orders.stream().map(RentalOrderEntity::getId).toList();
        Map<UUID, List<RentalOrderItemEntity>> itemsByOrder = itemRepo.findAllByOrderIdIn(orderIds)
            .stream().collect(Collectors.groupingBy(RentalOrderItemEntity::getOrderId));

        Map<UUID, Map<UUID, List<RentalStockApi.AssignedUnitInfo>>> assignedByOrder =
            rentalStockApi.findAssignedUnitsByOrders(shop.id(), orderIds);

        String q = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";
        Instant now = Instant.now(clock);

        return orders.stream()
            .filter(o -> {
                if (q.isEmpty()) return true;
                CustomerProfileEntity c = customerById.get(o.getCustomerId());
                if (o.getPublicCode().toLowerCase(Locale.ROOT).contains(q)) return true;
                if (c != null) {
                    if (c.getContactName() != null && c.getContactName().toLowerCase(Locale.ROOT).contains(q)) return true;
                    if (c.getContactPhone() != null && c.getContactPhone().toLowerCase(Locale.ROOT).contains(q)) return true;
                }
                return itemsByOrder.getOrDefault(o.getId(), List.of()).stream()
                    .anyMatch(i -> i.getProductTitle() != null && i.getProductTitle().toLowerCase(Locale.ROOT).contains(q));
            })
            .map(o -> support.buildResponse(
                o, customerById.get(o.getCustomerId()),
                itemsByOrder.getOrDefault(o.getId(), List.of()),
                shop, now, null, assignedByOrder.getOrDefault(o.getId(), Map.of())
            ))
            .toList();
    }
}
