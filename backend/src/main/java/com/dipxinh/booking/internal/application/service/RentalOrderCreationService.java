package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.booking.internal.domain.OrderChannel;
import com.dipxinh.booking.internal.domain.RentalPricingAndSettlementPolicy;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.booking.internal.web.dto.AccessoryCheckItem;
import com.dipxinh.booking.internal.web.dto.CreateStorefrontRentalOrderRequest;
import com.dipxinh.booking.internal.web.dto.CreateWalkInRentalOrderRequest;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.finance.api.RentalFinanceApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.util.BankAccountUtils;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import com.dipxinh.shared.util.TrackingTokenUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class RentalOrderCreationService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final SlidingWindowIpRateLimiter guestRateLimiter =
        new SlidingWindowIpRateLimiter(10, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter authenticatedIpRateLimiter =
        new SlidingWindowIpRateLimiter(20, Duration.ofMinutes(10));

    private record OrderLineSpec(UUID variantId, int quantity) {}

    private record CreateOrderCommand(
        ShopDirectory.ShopOperationalInfo shop,
        CustomerProfileEntity customer,
        OrderChannel channel,
        Instant pickupAt,
        Instant returnDueAt,
        String pickupMethod,
        String returnMethod,
        String deliveryAddress,
        BigDecimal explicitDeliveryFee,
        String alterationNote,
        List<OrderLineSpec> lines,
        boolean requirePublished,
        boolean confirmAdvanceImmediately,
        String paymentMethod,
        UUID actorUserId
    ) {}

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final RentalStockApi rentalStockApi;
    private final RentalFinanceApi rentalFinanceApi;
    private final ShopNotificationApi shopNotificationApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final RentalOrderSupport support;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String publicUrl;

    public RentalOrderCreationService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        RentalStockApi rentalStockApi,
        RentalFinanceApi rentalFinanceApi,
        ShopNotificationApi shopNotificationApi,
        CustomerDirectoryApi customerDirectoryApi,
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        RentalOrderSupport support,
        ObjectMapper objectMapper,
        Clock clock,
        @Value("${app.public-url:http://localhost:5173}") String publicUrl
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockApi = rentalStockApi;
        this.rentalFinanceApi = rentalFinanceApi;
        this.shopNotificationApi = shopNotificationApi;
        this.customerDirectoryApi = customerDirectoryApi;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.support = support;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
    }

    @Transactional
    public RentalOrderResponse createStorefrontOrder(
        String shopSlug,
        UUID userId,
        CreateStorefrontRentalOrderRequest request,
        String idempotencyKey,
        String clientIp
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shop.id(), "CREATE_STOREFRONT", idempotencyKey, userId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        if (Boolean.FALSE.equals(request.acceptedTerms())) {
            throw new BusinessRuleException("TERMS_NOT_ACCEPTED", "Vui lòng đồng ý điều khoản thuê và chính sách tiền cọc trước khi đặt đơn.");
        }
        if (!PhoneNormalizer.isValidVnPhone(request.customerPhone())) {
            throw new BusinessRuleException("INVALID_PHONE_NUMBER", "Số điện thoại không hợp lệ (cần 9–11 chữ số, bắt đầu bằng 0 hoặc +84).");
        }
        if (!BankAccountUtils.isConfigured(objectMapper, shop.bankAccountInfo())) {
            throw new BusinessRuleException(
                "SHOP_BANK_NOT_CONFIGURED",
                "Cửa hàng chưa cấu hình tài khoản ngân hàng nhận cọc online. Vui lòng liên hệ trực tiếp cửa hàng."
            );
        }

        Instant now = Instant.now(clock);
        if (userId == null) {
            guestRateLimiter.enforce(clientIp, now, "TOO_MANY_RENTAL_REQUESTS", "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút.");
        } else {
            authenticatedIpRateLimiter.enforce(clientIp, now, "TOO_MANY_RENTAL_REQUESTS", "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút.");
        }

        String normalizedPhone = PhoneNormalizer.normalize(request.customerPhone());
        long activePendingCount = orderRepo.countActivePendingByShopIdAndNormalizedPhone(shop.id(), normalizedPhone, now);
        if (activePendingCount >= RentalPricingAndSettlementPolicy.MAX_PENDING_ORDERS_PER_PHONE) {
            throw new TooManyRequestsException(
                "TOO_MANY_PENDING_ORDERS",
                "Số điện thoại này đang có " + activePendingCount + " đơn thuê chờ thanh toán tại cửa hàng. Vui lòng hoàn tất hoặc hủy đơn cũ trước khi đặt thêm."
            );
        }

        CustomerDirectoryApi.CustomerInfo customerInfo = userId != null
            ? customerDirectoryApi.findOrCreateStorefrontCustomer(shop.id(), userId, request.customerName(), request.customerPhone(), request.customerEmail())
            : customerDirectoryApi.findOrCreateGuestCustomer(shop.id(), request.customerName(), request.customerPhone(), request.customerEmail());
        CustomerProfileEntity customer = support.loadCustomer(customerInfo.id());

        List<OrderLineSpec> lines = request.items().stream()
            .map(i -> new OrderLineSpec(i.variantId(), i.quantity()))
            .toList();

        RentalOrderResponse created = createOrderCore(
            new CreateOrderCommand(
                shop, customer, OrderChannel.STOREFRONT,
                request.pickupAt(), request.returnDueAt(),
                request.pickupMethod(), request.returnMethod(),
                request.deliveryAddress(), null, request.alterationNote(),
                lines, true, false, "BANK_TRANSFER", userId
            ),
            idempotencyKey
        );

        support.recordIdempotencyKey(shop.id(), "CREATE_STOREFRONT", idempotencyKey, created.id(), userId, created.id());
        shopNotificationApi.notifyShopStaff(
            shop.id(),
            "RENTAL_ORDER_CREATED",
            created.id(),
            Map.of(
                "title", "Đơn thuê mới #" + created.publicCode(),
                "message", customer.getContactName() + " vừa đặt giữ chỗ thuê đồ.",
                "orderId", created.id().toString(),
                "publicCode", created.publicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders"
            )
        );
        return created;
    }

    @Transactional
    public RentalOrderResponse createWalkInOrder(
        UUID shopId,
        UUID actorUserId,
        CreateWalkInRentalOrderRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.STAFF);

        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shopId, "CREATE_WALK_IN", idempotencyKey, actorUserId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        CustomerDirectoryApi.CustomerInfo customerInfo = customerDirectoryApi.findOrCreateWalkInCustomer(
            shopId, request.customerName(), request.customerPhone(), request.customerEmail()
        );
        CustomerProfileEntity customer = support.loadCustomer(customerInfo.id());

        List<OrderLineSpec> lines = request.items().stream()
            .map(i -> new OrderLineSpec(i.variantId(), i.quantity()))
            .toList();

        RentalOrderResponse created = createOrderCore(
            new CreateOrderCommand(
                shop, customer, OrderChannel.IN_STORE_POS,
                request.pickupAt(), request.returnDueAt(),
                request.pickupMethod(), request.returnMethod(),
                request.deliveryAddress(), request.deliveryFee(), request.alterationNote(),
                lines, false, request.advancePaidImmediately(), request.paymentMethod(), actorUserId
            ),
            idempotencyKey
        );

        support.recordIdempotencyKey(shopId, "CREATE_WALK_IN", idempotencyKey, created.id(), actorUserId, created.id());
        return created;
    }

    private RentalOrderResponse createOrderCore(CreateOrderCommand cmd, String idempotencyKey) {
        Instant now = Instant.now(clock);
        if (cmd.pickupAt() == null || cmd.returnDueAt() == null || !cmd.pickupAt().isBefore(cmd.returnDueAt())) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian nhận đồ phải trước thời gian trả đồ");
        }
        if (cmd.channel() == OrderChannel.STOREFRONT && cmd.pickupAt().isBefore(now.minusSeconds(60))) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian nhận đồ không được nằm trong quá khứ");
        }
        if (Duration.between(cmd.pickupAt(), cmd.returnDueAt()).toDays() > 90) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian thuê tối đa là 90 ngày");
        }
        String pickupMethod = RentalOrderSupport.normalizePickupMethod(cmd.pickupMethod());
        if ("LOCAL_DELIVERY".equals(pickupMethod) && (cmd.deliveryAddress() == null || cmd.deliveryAddress().isBlank())) {
            throw new BusinessRuleException("MISSING_DELIVERY_ADDRESS", "Vui lòng nhập địa chỉ giao hàng");
        }
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new BusinessRuleException("EMPTY_ORDER_ITEMS", "Đơn thuê phải có ít nhất 1 sản phẩm");
        }

        // Merge duplicate variants and sort by UUID ascending to prevent FOR UPDATE deadlocks
        Map<UUID, Integer> qtyByVariant = new TreeMap<>();
        for (OrderLineSpec line : cmd.lines()) {
            if (line.quantity() <= 0) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Số lượng thuê phải lớn hơn 0");
            }
            try {
                qtyByVariant.merge(line.variantId(), line.quantity(), Math::addExact);
            } catch (ArithmeticException ex) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Tổng số lượng thuê vượt quá giới hạn cho phép");
            }
        }

        UUID shopId = cmd.shop().id();
        int bufferHours = cmd.shop().postReturnBufferHours();
        Instant blockEndAt = cmd.returnDueAt().plus(bufferHours, ChronoUnit.HOURS);
        int rentalDays = rentalStockApi.calculateRentalDays(cmd.pickupAt(), cmd.returnDueAt());

        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantMap = new LinkedHashMap<>();
        for (UUID variantId : qtyByVariant.keySet()) {
            CatalogQueryApi.VariantCatalogInfo info = catalogQueryApi.findVariant(shopId, variantId)
                .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm"));
            if (!info.supportsRental()) {
                throw new BusinessRuleException("VARIANT_NOT_RENTABLE", "Sản phẩm " + info.productTitle() + " không hỗ trợ cho thuê");
            }
            if (cmd.requirePublished() && !info.isPublished()) {
                throw new ResourceNotFoundException("PRODUCT_NOT_PUBLISHED", "Sản phẩm " + info.productTitle() + " hiện không mở bán/thuê");
            }
            variantMap.put(variantId, info);
        }

        Map<UUID, Integer> usableByVariant = new LinkedHashMap<>();
        for (UUID variantId : qtyByVariant.keySet()) {
            usableByVariant.put(variantId, rentalStockApi.lockAndGetUsableQuantity(shopId, variantId));
        }

        orderRepo.expireStaleHolds(shopId, now);

        BigDecimal totalRentalAmount = BigDecimal.ZERO;
        BigDecimal totalDepositRequired = BigDecimal.ZERO;
        List<AccessoryCheckItem> checklist = new ArrayList<>();
        List<RentalOrderItemEntity> pendingItems = new ArrayList<>();

        for (var entry : qtyByVariant.entrySet()) {
            UUID variantId = entry.getKey();
            int reqQty = entry.getValue();
            CatalogQueryApi.VariantCatalogInfo info = variantMap.get(variantId);

            int usableQty = usableByVariant.getOrDefault(variantId, 0);
            int peakBookedQty = rentalStockApi.computePeakBookedQuantity(shopId, variantId, cmd.pickupAt(), blockEndAt, bufferHours);
            int availableQty = Math.max(0, usableQty - peakBookedQty);
            if (reqQty > availableQty) {
                throw new ConflictException(
                    "INSUFFICIENT_RENTAL_STOCK",
                    "Mẫu %s (%s) chỉ còn %d chiếc trống trong khoảng thời gian đã chọn"
                        .formatted(info.productTitle(), formatVariantLabel(info), availableQty)
                );
            }

            RentalStockApi.RentalPriceBreakdown pricing = rentalStockApi.calculateVariantPricing(info, rentalDays, reqQty);
            totalRentalAmount = totalRentalAmount.add(pricing.lineRentalTotal());
            totalDepositRequired = totalDepositRequired.add(pricing.lineDepositTotal());

            pendingItems.add(new RentalOrderItemEntity(
                shopId, null, variantId, info.productId(), info.productTitle(),
                info.variantSku(), info.sizeLabel(), info.colorLabel(), reqQty,
                pricing.unitRentalAmount(), info.rentalBasePrice(), info.rentalBaseDays(),
                info.rentalExtraDayPrice(), info.securityDepositAmount(),
                pricing.lineRentalTotal(), pricing.lineDepositTotal()
            ));
            checklist.addAll(support.parseProductAccessories(info.includedAccessories(), reqQty));
        }

        BigDecimal deliveryFee = resolveDeliveryFee(cmd, totalRentalAmount);
        BigDecimal advanceRequired = RentalPricingAndSettlementPolicy.calculateAdvanceRequired(totalRentalAmount.add(deliveryFee));
        String returnMethod = RentalOrderSupport.normalizeReturnMethod(cmd.returnMethod());
        Instant holdExpiresAt = cmd.confirmAdvanceImmediately() ? null : now.plus(RentalPricingAndSettlementPolicy.HOLD_MINUTES, ChronoUnit.MINUTES);

        RentalOrderEntity order = new RentalOrderEntity(
            shopId, cmd.customer().getId(), RentalPricingAndSettlementPolicy.generatePublicCode(RANDOM),
            cmd.channel(), holdExpiresAt, cmd.pickupAt(), cmd.returnDueAt(), blockEndAt,
            pickupMethod, returnMethod, cmd.deliveryAddress(), deliveryFee, cmd.alterationNote(),
            support.serializeChecklist(checklist), totalRentalAmount, advanceRequired, totalDepositRequired, now
        );

        String rawTrackingToken = null;
        if (cmd.channel() == OrderChannel.STOREFRONT) {
            rawTrackingToken = TrackingTokenUtils.generateRawToken();
            order.setTrackingTokenHash(TrackingTokenUtils.sha256Hex(rawTrackingToken));
        }
        if (cmd.confirmAdvanceImmediately()) {
            order.confirmAdvance(advanceRequired, now);
        }

        RentalOrderEntity savedOrder = orderRepo.save(order);
        for (RentalOrderItemEntity item : pendingItems) {
            itemRepo.save(new RentalOrderItemEntity(
                shopId, savedOrder.getId(), item.getVariantId(), item.getProductId(),
                item.getProductTitle(), item.getVariantSku(), item.getSizeLabel(), item.getColorLabel(),
                item.getQuantity(), item.getAgreedUnitPrice(), item.getRentalBasePrice(),
                item.getRentalBaseDays(), item.getRentalExtraDayPrice(), item.getDepositPerUnit(),
                item.getLineRentalTotal(), item.getLineDepositTotal()
            ));
        }

        if (cmd.confirmAdvanceImmediately()) {
            rentalFinanceApi.recordAdvancePayment(
                shopId, savedOrder.getId(), advanceRequired, cmd.paymentMethod(), null, cmd.actorUserId(),
                RentalOrderSupport.effectiveKey(idempotencyKey, savedOrder.getId(), "WALK_IN_ADVANCE")
            );
        }

        if (cmd.channel() == OrderChannel.STOREFRONT) {
            String trackUrl = publicUrl + "/shop/" + cmd.shop().slug() + "/track?code="
                + savedOrder.getPublicCode() + "&token=" + rawTrackingToken;
            support.enqueueCustomerEmail(
                shopId, "RENTAL_ORDER_CREATED", savedOrder.getId(), cmd.customer(),
                "[" + cmd.shop().name() + "] Giữ chỗ đơn thuê #" + savedOrder.getPublicCode(),
                "Đơn thuê #" + savedOrder.getPublicCode() + " đang được giữ chỗ trong 15 phút. Số tiền cọc đặt trước 30%: "
                    + advanceRequired.toPlainString() + " đ. Vui lòng chuyển khoản và xác nhận tại: " + trackUrl
            );
        }

        return support.toResponse(savedOrder, cmd.customer(), cmd.shop(), rawTrackingToken);
    }

    private BigDecimal resolveDeliveryFee(CreateOrderCommand cmd, BigDecimal rentalAmount) {
        if (!"LOCAL_DELIVERY".equals(RentalOrderSupport.normalizePickupMethod(cmd.pickupMethod()))) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (cmd.explicitDeliveryFee() != null) {
            return cmd.explicitDeliveryFee().setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal freeThreshold = cmd.shop().freeShippingThreshold();
        if (freeThreshold != null && rentalAmount.compareTo(freeThreshold) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fee = cmd.shop().shippingFee();
        return (fee != null ? fee : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static String formatVariantLabel(CatalogQueryApi.VariantCatalogInfo info) {
        List<String> parts = new ArrayList<>();
        if (info.sizeLabel() != null && !info.sizeLabel().isBlank()) parts.add("Size " + info.sizeLabel());
        if (info.colorLabel() != null && !info.colorLabel().isBlank()) parts.add(info.colorLabel());
        return parts.isEmpty() ? info.variantSku() : String.join(" - ", parts);
    }
}
