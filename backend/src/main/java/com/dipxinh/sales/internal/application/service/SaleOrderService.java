package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.sales.internal.domain.SaleChannel;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyId;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleIdempotencyKeyRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.*;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SaleOrderService {

    private static final int SALE_HOLD_MINUTES = 30;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private record AggregatedLine(UUID variantId, int quantity) {}

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final SaleStockApi saleStockApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final ShopNotificationApi shopNotificationApi;
    private final SaleHoldExpirationService holdExpirationService;
    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SpringDataSaleIdempotencyKeyRepository idempotencyRepo;
    private final Clock clock;

    public SaleOrderService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        SaleStockApi saleStockApi,
        CustomerDirectoryApi customerDirectoryApi,
        ShopNotificationApi shopNotificationApi,
        SaleHoldExpirationService holdExpirationService,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SpringDataSaleIdempotencyKeyRepository idempotencyRepo,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.catalogQueryApi = catalogQueryApi;
        this.saleStockApi = saleStockApi;
        this.customerDirectoryApi = customerDirectoryApi;
        this.shopNotificationApi = shopNotificationApi;
        this.holdExpirationService = holdExpirationService;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.clock = clock;
    }

    @Transactional
    public SaleOrderResponse checkoutStorefront(
        String slug,
        UUID userId,
        StorefrontSaleCheckoutRequest request,
        String idempotencyKey
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findOrCreateStorefrontCustomer(
            shop.id(),
            userId,
            request.customerName(),
            request.customerPhone(),
            request.customerEmail()
        );

        String pickupMethod = normalizePickupMethod(request.pickupMethod());
        String deliveryAddress = normalizeAddress(pickupMethod, request.deliveryAddress());

        List<AggregatedLine> lines = aggregateAndSort(
            request.items().stream().map(i -> new AggregatedLine(i.variantId(), i.quantity())).toList()
        );

        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants = loadAndValidateVariants(shop.id(), lines, true);

        for (AggregatedLine line : lines) {
            saleStockApi.reserveStock(shop.id(), line.variantId(), line.quantity());
        }

        BigDecimal subtotal = computeSubtotal(lines, variants);
        BigDecimal shippingFee = computeShippingFee(shop, pickupMethod, subtotal);
        BigDecimal totalAmount = subtotal.add(shippingFee).setScale(2, RoundingMode.HALF_UP);

        Instant now = Instant.now(clock);
        Instant holdExpiresAt = now.plus(SALE_HOLD_MINUTES, ChronoUnit.MINUTES);
        String publicCode = generatePublicCode();

        SaleOrderEntity savedOrder = orderRepo.save(new SaleOrderEntity(
            shop.id(),
            customer.id(),
            publicCode,
            SaleChannel.STOREFRONT,
            SaleOrderStatus.PENDING_PAYMENT,
            pickupMethod,
            deliveryAddress,
            trimOrNull(request.customerNote()),
            subtotal,
            shippingFee,
            totalAmount,
            "BANK_TRANSFER",
            holdExpiresAt,
            userId,
            now
        ));

        List<SaleOrderItemEntity> savedItems = saveOrderItems(shop.id(), savedOrder.getId(), lines, variants);
        recordIdempotencyKey(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, savedOrder.getId(), now);

        shopNotificationApi.notifyShopStaff(
            shop.id(),
            "SALE_ORDER_CREATED",
            savedOrder.getId(),
            Map.of(
                "title", "Đơn mua mới #" + savedOrder.getPublicCode(),
                "message", customer.contactName() + " vừa đặt mua hàng (" + totalAmount.toPlainString() + " đ).",
                "orderId", savedOrder.getId().toString(),
                "publicCode", savedOrder.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders"
            )
        );

        return toResponse(savedOrder, savedItems, customer, shop);
    }

    @Transactional
    public SaleOrderResponse createPosSale(
        UUID shopId,
        UUID actorUserId,
        PosSaleRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shopId, "POS_SALE", idempotencyKey, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findOrCreateWalkInCustomer(
            shopId,
            request.customerName(),
            request.customerPhone(),
            request.customerEmail()
        );

        String pickupMethod = normalizePickupMethod(request.pickupMethod());
        String deliveryAddress = normalizeAddress(pickupMethod, request.deliveryAddress());
        String paymentMethod = normalizePaymentMethod(request.paymentMethod(), "CASH");

        List<AggregatedLine> lines = aggregateAndSort(
            request.items().stream().map(i -> new AggregatedLine(i.variantId(), i.quantity())).toList()
        );
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants = loadAndValidateVariants(shopId, lines, false);

        String publicCode = generatePublicCode();
        for (AggregatedLine line : lines) {
            saleStockApi.commitSaleOut(shopId, line.variantId(), line.quantity(), false, publicCode, actorUserId);
        }

        BigDecimal subtotal = computeSubtotal(lines, variants);
        BigDecimal shippingFee = computeShippingFee(shop, pickupMethod, subtotal);
        BigDecimal totalAmount = subtotal.add(shippingFee).setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now(clock);

        SaleOrderEntity order = new SaleOrderEntity(
            shopId,
            customer.id(),
            publicCode,
            SaleChannel.IN_STORE_POS,
            SaleOrderStatus.PAID,
            pickupMethod,
            deliveryAddress,
            trimOrNull(request.customerNote()),
            subtotal,
            shippingFee,
            totalAmount,
            paymentMethod,
            null,
            actorUserId,
            now
        );
        order.markPaid(paymentMethod, null, actorUserId, now);

        boolean markCompleted = request.markCompleted() != null
            ? request.markCompleted()
            : "IN_STORE".equals(pickupMethod);
        if (markCompleted) {
            order.markCompleted(actorUserId, now);
        }

        SaleOrderEntity savedOrder = orderRepo.save(order);
        List<SaleOrderItemEntity> savedItems = saveOrderItems(shopId, savedOrder.getId(), lines, variants);
        recordIdempotencyKey(shopId, "POS_SALE", idempotencyKey, savedOrder.getId(), now);

        return toResponse(savedOrder, savedItems, customer, shop);
    }

    @Transactional
    public SaleOrderResponse reportTransfer(UUID orderId, UUID userId, ReportSaleTransferRequest request) {
        SaleOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));

        if (!Objects.equals(customer.userId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn mua này");
        }

        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(order.getShopId());
        Instant now = Instant.now(clock);

        if (order.getStatus() == SaleOrderStatus.PENDING_PAYMENT && order.getTransferReportedAt() != null) {
            List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
            return toResponse(order, items, customer, shop);
        }

        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn mua không ở trạng thái chờ thanh toán");
        }

        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireSingleOrder(order.getId());
            throw new BusinessRuleException("HOLD_EXPIRED", "Thời gian giữ hàng 30 phút đã hết hạn, vui lòng đặt lại đơn mới");
        }

        String proofRef = request != null ? trimOrNull(request.transferProofRef()) : null;
        order.reportTransfer(proofRef, now);
        SaleOrderEntity saved = orderRepo.save(order);

        shopNotificationApi.notifyShopStaff(
            saved.getShopId(),
            "SALE_TRANSFER_REPORTED",
            saved.getId(),
            Map.of(
                "title", "Báo chuyển khoản đơn mua #" + saved.getPublicCode(),
                "message", customer.contactName() + " đã báo chuyển khoản thanh toán đơn mua"
                    + (proofRef != null ? " (" + proofRef + ")" : "") + ".",
                "orderId", saved.getId().toString(),
                "publicCode", saved.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders"
            )
        );

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(saved.getShopId(), saved.getId());
        return toResponse(saved, items, customer, shop);
    }

    @Transactional
    public SaleOrderResponse confirmPayment(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        ConfirmSalePaymentRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.PAID || order.getStatus() == SaleOrderStatus.COMPLETED) {
            return loadSingleResponse(order, shop);
        }

        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể xác nhận tiền cho đơn đang chờ thanh toán");
        }

        Instant now = Instant.now(clock);
        if (order.getTransferReportedAt() == null
            && order.getHoldExpiresAt() != null
            && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireSingleOrder(order.getId());
            throw new BusinessRuleException("HOLD_EXPIRED", "Đơn mua đã quá hạn giữ hàng 30 phút");
        }

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(shopId, orderId).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();

        for (SaleOrderItemEntity item : items) {
            saleStockApi.commitSaleOut(shopId, item.getVariantId(), item.getQuantity(), true, order.getPublicCode(), actorUserId);
        }

        String method = request != null && request.paymentMethod() != null
            ? normalizePaymentMethod(request.paymentMethod(), order.getPaymentMethod())
            : order.getPaymentMethod();
        String proofRef = request != null ? trimOrNull(request.transferProofRef()) : null;

        order.markPaid(method, proofRef, actorUserId, now);
        SaleOrderEntity saved = orderRepo.save(order);
        recordIdempotencyKey(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, orderId, now);

        return loadSingleResponse(saved, shop);
    }

    @Transactional
    public SaleOrderResponse completeOrder(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.COMPLETED) {
            return loadSingleResponse(order, shop);
        }
        if (order.getStatus() != SaleOrderStatus.PAID) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể hoàn tất giao hàng cho đơn đã thanh toán (PAID)");
        }

        order.markCompleted(actorUserId, Instant.now(clock));
        SaleOrderEntity saved = orderRepo.save(order);
        return loadSingleResponse(saved, shop);
    }

    @Transactional
    public SaleOrderResponse cancelOrder(UUID shopId, UUID orderId, UUID actorUserId, CancelSaleOrderRequest request) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.CANCELLED || order.getStatus() == SaleOrderStatus.EXPIRED) {
            return loadSingleResponse(order, shop);
        }

        String reason = request != null && trimOrNull(request.reason()) != null
            ? trimOrNull(request.reason())
            : "Hủy đơn bán hàng";

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(shopId, orderId).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();

        if (order.getStatus() == SaleOrderStatus.PENDING_PAYMENT) {
            for (SaleOrderItemEntity item : items) {
                saleStockApi.releaseReservation(shopId, item.getVariantId(), item.getQuantity());
            }
        } else if (order.getStatus() == SaleOrderStatus.PAID || order.getStatus() == SaleOrderStatus.COMPLETED) {
            tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
            for (SaleOrderItemEntity item : items) {
                saleStockApi.restockCancelledSale(shopId, item.getVariantId(), item.getQuantity(), order.getPublicCode(), reason, actorUserId);
            }
        }

        order.markCancelled(reason, Instant.now(clock));
        SaleOrderEntity saved = orderRepo.save(order);
        return loadSingleResponse(saved, shop);
    }

    @Transactional(readOnly = true)
    public List<SaleOrderResponse> listShopOrders(UUID shopId, UUID actorUserId, String statusFilter, String search) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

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

        List<SaleOrderResponse> responses = mapOrders(orders, Map.of(shopId, shop));
        if (search == null || search.isBlank()) {
            return responses;
        }
        String q = search.trim().toLowerCase(Locale.ROOT);
        return responses.stream()
            .filter(o -> o.publicCode().toLowerCase(Locale.ROOT).contains(q)
                || (o.customer() != null && o.customer().name() != null && o.customer().name().toLowerCase(Locale.ROOT).contains(q))
                || (o.customer() != null && o.customer().phone() != null && o.customer().phone().toLowerCase(Locale.ROOT).contains(q)))
            .toList();
    }

    @Transactional(readOnly = true)
    public SaleOrderResponse getShopOrder(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));
        return loadSingleResponse(order, shop);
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
        return toResponse(order, items, customer, shop);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ShopDirectory.ShopOperationalInfo loadShopOperationalInfo(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    private Optional<SaleOrderResponse> findIdempotentOrder(
        UUID shopId,
        String operation,
        String idempotencyKey,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        return idempotencyRepo.findById(new SaleIdempotencyKeyId(shopId, operation, idempotencyKey.trim()))
            .flatMap(k -> orderRepo.findByShopIdAndId(shopId, k.getOrderId()))
            .map(o -> loadSingleResponse(o, shop));
    }

    private void recordIdempotencyKey(UUID shopId, String operation, String key, UUID orderId, Instant now) {
        if (key == null || key.isBlank()) {
            return;
        }
        idempotencyRepo.save(new SaleIdempotencyKeyEntity(shopId, operation, key.trim(), orderId, now));
    }

    private List<AggregatedLine> aggregateAndSort(List<AggregatedLine> rawLines) {
        Map<UUID, Integer> qtyByVariant = new HashMap<>();
        for (AggregatedLine l : rawLines) {
            qtyByVariant.merge(l.variantId(), l.quantity(), Integer::sum);
        }
        return qtyByVariant.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(e -> new AggregatedLine(e.getKey(), e.getValue()))
            .toList();
    }

    private Map<UUID, CatalogQueryApi.VariantCatalogInfo> loadAndValidateVariants(
        UUID shopId,
        List<AggregatedLine> lines,
        boolean requirePublished
    ) {
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> map = new LinkedHashMap<>();
        for (AggregatedLine line : lines) {
            CatalogQueryApi.VariantCatalogInfo info = catalogQueryApi.findVariant(shopId, line.variantId())
                .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm"));
            if (requirePublished && !info.isPublished()) {
                throw new BusinessRuleException("PRODUCT_NOT_PUBLISHED", "Sản phẩm '" + info.productTitle() + "' hiện chưa được đăng bán");
            }
            if (!info.supportsSale() || info.salePrice() == null || info.salePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("VARIANT_NOT_FOR_SALE", "Mẫu '" + info.productTitle() + "' không mở bán");
            }
            map.put(line.variantId(), info);
        }
        return map;
    }

    private BigDecimal computeSubtotal(List<AggregatedLine> lines, Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants) {
        BigDecimal sum = BigDecimal.ZERO;
        for (AggregatedLine line : lines) {
            CatalogQueryApi.VariantCatalogInfo v = variants.get(line.variantId());
            sum = sum.add(v.salePrice().multiply(BigDecimal.valueOf(line.quantity())));
        }
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal computeShippingFee(ShopDirectory.ShopOperationalInfo shop, String pickupMethod, BigDecimal subtotal) {
        if (!"LOCAL_DELIVERY".equals(pickupMethod)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (shop.freeShippingThreshold() != null && subtotal.compareTo(shop.freeShippingThreshold()) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fee = shop.shippingFee() != null ? shop.shippingFee() : BigDecimal.ZERO;
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    private List<SaleOrderItemEntity> saveOrderItems(
        UUID shopId,
        UUID orderId,
        List<AggregatedLine> lines,
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants
    ) {
        List<SaleOrderItemEntity> entities = new ArrayList<>();
        for (AggregatedLine line : lines) {
            CatalogQueryApi.VariantCatalogInfo v = variants.get(line.variantId());
            BigDecimal lineTotal = v.salePrice().multiply(BigDecimal.valueOf(line.quantity())).setScale(2, RoundingMode.HALF_UP);
            entities.add(itemRepo.save(new SaleOrderItemEntity(
                shopId,
                orderId,
                v.variantId(),
                v.productId(),
                v.productTitle(),
                v.variantSku(),
                v.sizeLabel(),
                v.colorLabel(),
                line.quantity(),
                v.salePrice(),
                lineTotal
            )));
        }
        return entities;
    }

    private SaleOrderResponse loadSingleResponse(SaleOrderEntity order, ShopDirectory.ShopOperationalInfo shop) {
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId()).orElse(null);
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return toResponse(order, items, customer, shop);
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
                return toResponse(
                    o,
                    itemsByOrder.getOrDefault(o.getId(), List.of()),
                    customers.get(o.getCustomerId()),
                    s
                );
            })
            .toList();
    }

    private SaleOrderResponse toResponse(
        SaleOrderEntity order,
        List<SaleOrderItemEntity> items,
        CustomerDirectoryApi.CustomerInfo customer,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        return new SaleOrderResponse(
            order.getId(),
            order.getShopId(),
            shop != null ? shop.slug() : null,
            shop != null ? shop.name() : null,
            shop != null ? shop.bankAccountInfo() : null,
            order.getPublicCode(),
            order.getChannel().name(),
            order.getStatus().name(),
            order.getPickupMethod(),
            order.getDeliveryAddress(),
            order.getCustomerNote(),
            customer != null
                ? new SaleOrderResponse.CustomerSummary(customer.id(), customer.contactName(), customer.contactPhone(), customer.contactEmail())
                : null,
            order.getSubtotalAmount(),
            order.getShippingFee(),
            order.getTotalAmount(),
            order.getPaidAmount(),
            order.getPaymentMethod(),
            order.getHoldExpiresAt(),
            order.getTransferReportedAt(),
            order.getTransferProofRef(),
            order.getPaidAt(),
            order.getCompletedAt(),
            order.getCancelledAt(),
            order.getCancelReason(),
            order.getCreatedAt(),
            items.stream()
                .map(i -> new SaleOrderResponse.LineItemResponse(
                    i.getId(),
                    i.getVariantId(),
                    i.getProductId(),
                    i.getProductTitle(),
                    i.getVariantSku(),
                    i.getSizeLabel(),
                    i.getColorLabel(),
                    i.getQuantity(),
                    i.getUnitSalePrice(),
                    i.getLineTotal()
                ))
                .toList()
        );
    }

    private static String normalizePickupMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return "IN_STORE";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!"IN_STORE".equals(upper) && !"LOCAL_DELIVERY".equals(upper)) {
            throw new BusinessRuleException("INVALID_PICKUP_METHOD", "Hình thức nhận hàng phải là IN_STORE hoặc LOCAL_DELIVERY");
        }
        return upper;
    }

    private static String normalizeAddress(String pickupMethod, String rawAddress) {
        String trimmed = trimOrNull(rawAddress);
        if ("LOCAL_DELIVERY".equals(pickupMethod) && trimmed == null) {
            throw new BusinessRuleException("DELIVERY_ADDRESS_REQUIRED", "Vui lòng nhập địa chỉ giao hàng");
        }
        return trimmed;
    }

    private static String normalizePaymentMethod(String raw, String fallback) {
        String candidate = trimOrNull(raw);
        if (candidate == null) {
            return fallback;
        }
        String upper = candidate.toUpperCase(Locale.ROOT);
        if (!"CASH".equals(upper) && !"BANK_TRANSFER".equals(upper)) {
            throw new BusinessRuleException("INVALID_PAYMENT_METHOD", "Phương thức thanh toán phải là CASH hoặc BANK_TRANSFER");
        }
        return upper;
    }

    private static String trimOrNull(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String generatePublicCode() {
        StringBuilder sb = new StringBuilder("DXM-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
