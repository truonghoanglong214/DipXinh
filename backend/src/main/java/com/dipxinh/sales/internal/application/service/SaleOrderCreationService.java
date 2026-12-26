package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.sales.internal.domain.SaleChannel;
import com.dipxinh.sales.internal.domain.SaleOrderPolicy;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.PosSaleRequest;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.sales.internal.web.dto.StorefrontSaleCheckoutRequest;
import com.dipxinh.shared.exception.BusinessRuleException;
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
public class SaleOrderCreationService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final SlidingWindowIpRateLimiter guestRateLimiter =
        new SlidingWindowIpRateLimiter(10, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter authenticatedIpRateLimiter =
        new SlidingWindowIpRateLimiter(20, Duration.ofMinutes(10));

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
    private final SaleOrderSupport support;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String publicUrl;

    public SaleOrderCreationService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        SaleStockApi saleStockApi,
        CustomerDirectoryApi customerDirectoryApi,
        ShopNotificationApi shopNotificationApi,
        SaleHoldExpirationService holdExpirationService,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SaleOrderSupport support,
        ObjectMapper objectMapper,
        Clock clock,
        @Value("${app.public-url:http://localhost:5173}") String publicUrl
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
        this.support = support;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
    }

    @Transactional
    public SaleOrderResponse checkoutStorefront(
        String slug, UUID userId, StorefrontSaleCheckoutRequest request, String idempotencyKey, String clientIp
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Optional<SaleOrderResponse> replay = support.findIdempotentOrder(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, userId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (!PhoneNormalizer.isValidVnPhone(request.customerPhone())) {
            throw new BusinessRuleException("INVALID_PHONE_NUMBER", "Số điện thoại không hợp lệ (cần 9–11 chữ số, bắt đầu bằng 0 hoặc +84).");
        }
        String paymentMethod = SaleOrderSupport.normalizeStorefrontPaymentMethod(request.paymentMethod());
        if ("BANK_TRANSFER".equals(paymentMethod) && !BankAccountUtils.isConfigured(objectMapper, shop.bankAccountInfo())) {
            throw new BusinessRuleException(
                "SHOP_BANK_NOT_CONFIGURED",
                "Cửa hàng chưa cấu hình tài khoản ngân hàng nhận chuyển khoản. Vui lòng chọn COD hoặc liên hệ trực tiếp cửa hàng."
            );
        }

        Instant now = Instant.now(clock);
        if (userId == null) {
            guestRateLimiter.enforce(clientIp, now, "TOO_MANY_SALE_REQUESTS", "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút.");
        } else {
            authenticatedIpRateLimiter.enforce(clientIp, now, "TOO_MANY_SALE_REQUESTS", "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút.");
        }

        holdExpirationService.expireExpiredForShopInCurrentTx(shop.id(), now);

        String normalizedPhone = PhoneNormalizer.normalize(request.customerPhone());
        long activePendingCount = orderRepo.countActivePendingByShopIdAndNormalizedPhone(shop.id(), normalizedPhone, now);
        if (activePendingCount >= SaleOrderPolicy.MAX_PENDING_ORDERS_PER_PHONE) {
            throw new TooManyRequestsException(
                "TOO_MANY_PENDING_ORDERS",
                "Số điện thoại này đang có " + activePendingCount + " đơn mua chờ thanh toán tại cửa hàng. Vui lòng hoàn tất hoặc hủy đơn cũ trước khi đặt thêm."
            );
        }

        CustomerDirectoryApi.CustomerInfo customer = userId != null
            ? customerDirectoryApi.findOrCreateStorefrontCustomer(shop.id(), userId, request.customerName(), request.customerPhone(), request.customerEmail())
            : customerDirectoryApi.findOrCreateGuestCustomer(shop.id(), request.customerName(), request.customerPhone(), request.customerEmail());

        String pickupMethod = SaleOrderSupport.normalizePickupMethod(request.pickupMethod());
        String deliveryAddress = SaleOrderSupport.normalizeAddress(pickupMethod, request.deliveryAddress());

        List<AggregatedLine> lines = aggregateAndSort(
            request.items().stream().map(i -> new AggregatedLine(i.variantId(), i.quantity())).toList()
        );
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants = loadAndValidateVariants(shop.id(), lines, true);

        for (AggregatedLine line : lines) {
            saleStockApi.reserveStock(shop.id(), line.variantId(), line.quantity());
        }

        BigDecimal subtotal = computeSubtotal(lines, variants);
        BigDecimal shippingFee = SaleOrderPolicy.calculateShippingFee(pickupMethod, subtotal, shop.shippingFee(), shop.freeShippingThreshold());
        BigDecimal totalAmount = subtotal.add(shippingFee).setScale(2, RoundingMode.HALF_UP);

        int codHours = Math.max(1, shop.codConfirmationHours());
        Instant holdExpiresAt = "COD".equals(paymentMethod)
            ? now.plus(codHours, ChronoUnit.HOURS)
            : now.plus(SaleOrderPolicy.SALE_HOLD_MINUTES, ChronoUnit.MINUTES);
        String publicCode = SaleOrderPolicy.generatePublicCode(RANDOM);
        String rawTrackingToken = TrackingTokenUtils.generateRawToken();

        SaleOrderEntity entity = new SaleOrderEntity(
            shop.id(), customer.id(), publicCode, SaleChannel.STOREFRONT, SaleOrderStatus.PENDING_PAYMENT,
            pickupMethod, deliveryAddress, SaleOrderSupport.trimOrNull(request.customerNote()),
            subtotal, shippingFee, totalAmount, paymentMethod, holdExpiresAt, userId, now
        );
        entity.setTrackingTokenHash(TrackingTokenUtils.sha256Hex(rawTrackingToken));
        SaleOrderEntity savedOrder = orderRepo.save(entity);

        List<SaleOrderItemEntity> savedItems = saveOrderItems(shop.id(), savedOrder.getId(), lines, variants);
        support.recordIdempotencyKey(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, savedOrder.getId(), userId, savedOrder.getId(), now);

        shopNotificationApi.notifyShopStaff(
            shop.id(), "SALE_ORDER_CREATED", savedOrder.getId(),
            Map.of(
                "title", "Đơn mua mới #" + savedOrder.getPublicCode() + ("COD".equals(paymentMethod) ? " (COD)" : ""),
                "message", customer.contactName() + " vừa đặt mua hàng (" + totalAmount.toPlainString() + " đ - " + paymentMethod + ").",
                "orderId", savedOrder.getId().toString(),
                "publicCode", savedOrder.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders?tab=sales"
            )
        );

        String trackUrl = publicUrl + "/shop/" + shop.slug() + "/track?code="
            + savedOrder.getPublicCode() + "&token=" + rawTrackingToken;
        String subject = "COD".equals(paymentMethod)
            ? "[" + shop.name() + "] Xác nhận đơn mua COD #" + savedOrder.getPublicCode()
            : "[" + shop.name() + "] Giữ hàng đơn mua #" + savedOrder.getPublicCode();
        String text = "COD".equals(paymentMethod)
            ? "Đơn mua COD #" + savedOrder.getPublicCode() + " tổng " + totalAmount.toPlainString()
                + " đ đã được ghi nhận (thanh toán tiền mặt khi nhận hàng). Theo dõi đơn tại: " + trackUrl
            : "Đơn mua #" + savedOrder.getPublicCode() + " tổng " + totalAmount.toPlainString()
                + " đ đang được giữ hàng trong 30 phút. Vui lòng chuyển khoản và xác nhận tại: " + trackUrl;
        support.enqueueCustomerEmail(shop.id(), "SALE_ORDER_CREATED", savedOrder.getId(), customer.contactEmail(), customer.contactName(), subject, text);

        return support.toResponse(savedOrder, savedItems, customer, shop, rawTrackingToken);
    }

    @Transactional
    public SaleOrderResponse createPosSale(UUID shopId, UUID actorUserId, PosSaleRequest request, String idempotencyKey) {
        tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = support.findIdempotentOrder(shopId, "POS_SALE", idempotencyKey, actorUserId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        Instant now = Instant.now(clock);
        holdExpirationService.expireExpiredForShopInCurrentTx(shopId, now);

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findOrCreateWalkInCustomer(
            shopId, request.customerName(), request.customerPhone(), request.customerEmail()
        );
        String pickupMethod = SaleOrderSupport.normalizePickupMethod(request.pickupMethod());
        String deliveryAddress = SaleOrderSupport.normalizeAddress(pickupMethod, request.deliveryAddress());
        String paymentMethod = SaleOrderSupport.normalizePaymentMethod(request.paymentMethod(), "CASH");

        List<AggregatedLine> lines = aggregateAndSort(
            request.items().stream().map(i -> new AggregatedLine(i.variantId(), i.quantity())).toList()
        );
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants = loadAndValidateVariants(shopId, lines, false);

        String publicCode = SaleOrderPolicy.generatePublicCode(RANDOM);
        for (AggregatedLine line : lines) {
            saleStockApi.commitSaleOut(shopId, line.variantId(), line.quantity(), false, publicCode, actorUserId);
        }

        BigDecimal subtotal = computeSubtotal(lines, variants);
        BigDecimal shippingFee = SaleOrderPolicy.calculateShippingFee(pickupMethod, subtotal, shop.shippingFee(), shop.freeShippingThreshold());
        BigDecimal totalAmount = subtotal.add(shippingFee).setScale(2, RoundingMode.HALF_UP);

        SaleOrderEntity order = new SaleOrderEntity(
            shopId, customer.id(), publicCode, SaleChannel.IN_STORE_POS, SaleOrderStatus.PAID,
            pickupMethod, deliveryAddress, SaleOrderSupport.trimOrNull(request.customerNote()),
            subtotal, shippingFee, totalAmount, paymentMethod, null, actorUserId, now
        );
        order.markPaid(paymentMethod, null, actorUserId, now);
        boolean markCompleted = request.markCompleted() != null ? request.markCompleted() : "IN_STORE".equals(pickupMethod);
        if (markCompleted) {
            order.markCompleted(actorUserId, now);
        }

        SaleOrderEntity savedOrder = orderRepo.save(order);
        List<SaleOrderItemEntity> savedItems = saveOrderItems(shopId, savedOrder.getId(), lines, variants);
        support.recordIdempotencyKey(shopId, "POS_SALE", idempotencyKey, savedOrder.getId(), actorUserId, savedOrder.getId(), now);

        String methodLabel = "BANK_TRANSFER".equals(paymentMethod) ? "Chuyển khoản" : "Tiền mặt";
        support.enqueueCustomerEmail(
            shop.id(), "SALE_POS_RECEIPT", savedOrder.getId(), customer.contactEmail(), customer.contactName(),
            "[" + shop.name() + "] Xác nhận hóa đơn mua hàng #" + savedOrder.getPublicCode(),
            "Đơn mua tại quầy #" + savedOrder.getPublicCode() + " đã thanh toán "
                + totalAmount.toPlainString() + " đ (" + methodLabel + "). Cảm ơn quý khách đã mua sắm tại " + shop.name() + "!"
        );
        return support.toResponse(savedOrder, savedItems, customer, shop);
    }

    private List<AggregatedLine> aggregateAndSort(List<AggregatedLine> rawLines) {
        Map<UUID, Integer> qtyByVariant = new HashMap<>();
        for (AggregatedLine l : rawLines) {
            if (l.quantity() <= 0) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Số lượng sản phẩm phải lớn hơn 0.");
            }
            try {
                qtyByVariant.merge(l.variantId(), l.quantity(), Math::addExact);
            } catch (ArithmeticException ex) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Tổng số lượng sản phẩm vượt quá giới hạn cho phép.");
            }
        }
        return qtyByVariant.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(e -> new AggregatedLine(e.getKey(), e.getValue()))
            .toList();
    }

    private Map<UUID, CatalogQueryApi.VariantCatalogInfo> loadAndValidateVariants(
        UUID shopId, List<AggregatedLine> lines, boolean requirePublished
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
            sum = sum.add(variants.get(line.variantId()).salePrice().multiply(BigDecimal.valueOf(line.quantity())));
        }
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    private List<SaleOrderItemEntity> saveOrderItems(
        UUID shopId, UUID orderId, List<AggregatedLine> lines, Map<UUID, CatalogQueryApi.VariantCatalogInfo> variants
    ) {
        List<SaleOrderItemEntity> entities = new ArrayList<>();
        for (AggregatedLine line : lines) {
            CatalogQueryApi.VariantCatalogInfo v = variants.get(line.variantId());
            BigDecimal lineTotal = v.salePrice().multiply(BigDecimal.valueOf(line.quantity())).setScale(2, RoundingMode.HALF_UP);
            entities.add(itemRepo.save(new SaleOrderItemEntity(
                shopId, orderId, v.variantId(), v.productId(), v.productTitle(),
                v.variantSku(), v.sizeLabel(), v.colorLabel(), line.quantity(), v.salePrice(), lineTotal
            )));
        }
        return entities;
    }
}
