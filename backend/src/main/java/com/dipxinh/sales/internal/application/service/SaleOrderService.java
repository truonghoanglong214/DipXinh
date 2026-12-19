package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.notification.api.EmailOutboxApi;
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
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ExpiredHoldException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.util.BankAccountUtils;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import com.dipxinh.shared.util.TrackingTokenUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.stream.Collectors;

@Service
public class SaleOrderService {

    private static final int SALE_HOLD_MINUTES = 30;
    private static final int MAX_PENDING_ORDERS_PER_PHONE = 2;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SlidingWindowIpRateLimiter guestRateLimiter =
        new SlidingWindowIpRateLimiter(15, Duration.ofMinutes(10));

    private record AggregatedLine(UUID variantId, int quantity) {}

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final SaleStockApi saleStockApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final ShopNotificationApi shopNotificationApi;
    private final EmailOutboxApi emailOutboxApi;
    private final SaleHoldExpirationService holdExpirationService;
    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SpringDataSaleIdempotencyKeyRepository idempotencyRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String publicUrl;

    public SaleOrderService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        SaleStockApi saleStockApi,
        CustomerDirectoryApi customerDirectoryApi,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        SaleHoldExpirationService holdExpirationService,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SpringDataSaleIdempotencyKeyRepository idempotencyRepo,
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
        this.emailOutboxApi = emailOutboxApi;
        this.holdExpirationService = holdExpirationService;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
    }

    @Transactional
    public SaleOrderResponse checkoutStorefront(
        String slug,
        UUID userId,
        StorefrontSaleCheckoutRequest request,
        String idempotencyKey
    ) {
        return checkoutStorefront(slug, userId, request, idempotencyKey, null);
    }

    @Transactional
    public SaleOrderResponse checkoutStorefront(
        String slug,
        UUID userId,
        StorefrontSaleCheckoutRequest request,
        String idempotencyKey,
        String clientIp
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, userId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        if (!PhoneNormalizer.isValidVnPhone(request.customerPhone())) {
            throw new BusinessRuleException("INVALID_PHONE_NUMBER", "Số điện thoại không hợp lệ (cần 9–11 chữ số, bắt đầu bằng 0 hoặc +84).");
        }

        String paymentMethod = normalizeStorefrontPaymentMethod(request.paymentMethod());
        if ("BANK_TRANSFER".equals(paymentMethod) && !BankAccountUtils.isConfigured(objectMapper, shop.bankAccountInfo())) {
            throw new BusinessRuleException(
                "SHOP_BANK_NOT_CONFIGURED",
                "Cửa hàng chưa cấu hình tài khoản ngân hàng nhận chuyển khoản. Vui lòng chọn COD hoặc liên hệ trực tiếp cửa hàng."
            );
        }

        Instant now = Instant.now(clock);
        if (userId == null) {
            guestRateLimiter.enforce(
                clientIp,
                now,
                "TOO_MANY_SALE_REQUESTS",
                "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút."
            );
        }

        holdExpirationService.expireExpiredForShopInCurrentTx(shop.id(), now);

        String normalizedPhone = PhoneNormalizer.normalize(request.customerPhone());
        long activePendingCount = orderRepo.countActivePendingByShopIdAndNormalizedPhone(shop.id(), normalizedPhone, now);
        if (activePendingCount >= MAX_PENDING_ORDERS_PER_PHONE) {
            throw new TooManyRequestsException(
                "TOO_MANY_PENDING_ORDERS",
                "Số điện thoại này đang có " + activePendingCount + " đơn mua chờ thanh toán tại cửa hàng. Vui lòng hoàn tất hoặc hủy đơn cũ trước khi đặt thêm."
            );
        }

        CustomerDirectoryApi.CustomerInfo customer = userId != null
            ? customerDirectoryApi.findOrCreateStorefrontCustomer(
                shop.id(),
                userId,
                request.customerName(),
                request.customerPhone(),
                request.customerEmail()
            )
            : customerDirectoryApi.findOrCreateGuestCustomer(
                shop.id(),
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

        Instant holdExpiresAt = "COD".equals(paymentMethod) ? null : now.plus(SALE_HOLD_MINUTES, ChronoUnit.MINUTES);
        String publicCode = generatePublicCode();
        String rawTrackingToken = TrackingTokenUtils.generateRawToken();

        SaleOrderEntity entity = new SaleOrderEntity(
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
            paymentMethod,
            holdExpiresAt,
            userId,
            now
        );
        entity.setTrackingTokenHash(TrackingTokenUtils.sha256Hex(rawTrackingToken));
        SaleOrderEntity savedOrder = orderRepo.save(entity);

        List<SaleOrderItemEntity> savedItems = saveOrderItems(shop.id(), savedOrder.getId(), lines, variants);
        recordIdempotencyKey(shop.id(), "STOREFRONT_SALE_CHECKOUT", idempotencyKey, savedOrder.getId(), userId, savedOrder.getId(), now);

        shopNotificationApi.notifyShopStaff(
            shop.id(),
            "SALE_ORDER_CREATED",
            savedOrder.getId(),
            Map.of(
                "title", "Đơn mua mới #" + savedOrder.getPublicCode() + ("COD".equals(paymentMethod) ? " (COD)" : ""),
                "message", customer.contactName() + " vừa đặt mua hàng (" + totalAmount.toPlainString() + " đ - " + paymentMethod + ").",
                "orderId", savedOrder.getId().toString(),
                "publicCode", savedOrder.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders?tab=sales"
            )
        );

        if (customer.contactEmail() != null && !customer.contactEmail().isBlank()) {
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
            String html = "<p>Xin chào <strong>" + escapeHtml(customer.contactName()) + "</strong>,</p><p>" + escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shop.id(), "SALE_ORDER_CREATED", savedOrder.getId(), customer.contactEmail(), subject, html, text);
        }

        return toResponse(savedOrder, savedItems, customer, shop, rawTrackingToken);
    }

    @Transactional
    public SaleOrderResponse createPosSale(
        UUID shopId,
        UUID actorUserId,
        PosSaleRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shopId, "POS_SALE", idempotencyKey, actorUserId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        holdExpirationService.expireExpiredForShopInCurrentTx(shopId, Instant.now(clock));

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
        recordIdempotencyKey(shopId, "POS_SALE", idempotencyKey, savedOrder.getId(), actorUserId, savedOrder.getId(), now);

        if (customer.contactEmail() != null && !customer.contactEmail().isBlank()) {
            String subject = "[" + shop.name() + "] Xác nhận hóa đơn mua hàng #" + savedOrder.getPublicCode();
            String methodLabel = "BANK_TRANSFER".equals(paymentMethod) ? "Chuyển khoản" : "Tiền mặt";
            String text = "Đơn mua tại quầy #" + savedOrder.getPublicCode() + " đã thanh toán "
                + totalAmount.toPlainString() + " đ (" + methodLabel + "). Cảm ơn quý khách đã mua sắm tại " + shop.name() + "!";
            String html = "<p>Xin chào <strong>" + escapeHtml(customer.contactName()) + "</strong>,</p><p>" + escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shop.id(), "SALE_POS_RECEIPT", savedOrder.getId(), customer.contactEmail(), subject, html, text);
        }

        return toResponse(savedOrder, savedItems, customer, shop);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse reportTransfer(UUID orderId, UUID userId, ReportSaleTransferRequest request) {
        SaleOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));

        if (!Objects.equals(customer.userId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn mua này");
        }

        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(order.getShopId());
        String proofRef = request != null ? trimOrNull(request.transferProofRef()) : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional(readOnly = true)
    public SaleOrderResponse trackPublicOrder(String slug, PublicSaleTrackRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shop.id(), request.publicCode().trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        verifyPublicOrderAccess(order, customer, request.customerPhone(), request.trackingToken());
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return toResponse(order, items, customer, shop, null);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse reportPublicTransfer(String slug, String publicCode, PublicSaleReportTransferRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        verifyPublicOrderAccess(
            order,
            customer,
            request != null ? request.customerPhone() : null,
            request != null ? request.trackingToken() : null
        );
        String proofRef = request != null ? trimOrNull(request.transferProofRef()) : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional
    public SaleOrderResponse cancelPublicPendingOrder(String slug, String publicCode, PublicSaleCancelRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        verifyPublicOrderAccess(
            order,
            customer,
            request != null ? request.customerPhone() : null,
            request != null ? request.trackingToken() : null
        );
        String reason = request != null && trimOrNull(request.reason()) != null
            ? trimOrNull(request.reason())
            : "Khách tự hủy đơn mua chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, reason);
    }

    @Transactional
    public SaleOrderResponse cancelMyPendingOrder(UUID orderId, UUID userId, String reason) {
        SaleOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        if (!Objects.equals(customer.userId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn mua này");
        }
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(order.getShopId());
        String finalReason = trimOrNull(reason) != null ? trimOrNull(reason) : "Khách tự hủy đơn mua chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, finalReason);
    }

    private SaleOrderResponse reportTransferCore(
        SaleOrderEntity order,
        CustomerDirectoryApi.CustomerInfo customer,
        ShopDirectory.ShopOperationalInfo shop,
        String proofRef
    ) {
        Instant now = Instant.now(clock);

        if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
            throw new BusinessRuleException("COD_NO_TRANSFER_NEEDED", "Đơn COD thanh toán khi nhận hàng, không cần báo chuyển khoản.");
        }

        if (order.getStatus() == SaleOrderStatus.PENDING_PAYMENT && order.getTransferReportedAt() != null) {
            List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
            return toResponse(order, items, customer, shop, null);
        }

        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn mua không ở trạng thái chờ thanh toán");
        }

        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireLockedOrderInCurrentTx(order, now);
            throw new ExpiredHoldException("Thời gian giữ hàng 30 phút đã hết hạn, vui lòng đặt lại đơn mới");
        }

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
                "targetPath", "/dashboard/" + shop.slug() + "/orders?tab=sales"
            )
        );

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(saved.getShopId(), saved.getId());
        return toResponse(saved, items, customer, shop, null);
    }

    private SaleOrderResponse cancelPendingOrderCore(
        SaleOrderEntity order,
        CustomerDirectoryApi.CustomerInfo customer,
        ShopDirectory.ShopOperationalInfo shop,
        String reason
    ) {
        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new ConflictException(
                "INVALID_ORDER_STATE",
                "Chỉ có thể tự hủy đơn khi đang ở trạng thái chờ thanh toán."
            );
        }
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();
        for (SaleOrderItemEntity item : items) {
            saleStockApi.releaseReservation(order.getShopId(), item.getVariantId(), item.getQuantity());
        }
        order.markCancelled(reason, Instant.now(clock));
        SaleOrderEntity saved = orderRepo.save(order);
        return toResponse(saved, items, customer, shop, null);
    }

    private void verifyPublicOrderAccess(
        SaleOrderEntity order,
        CustomerDirectoryApi.CustomerInfo customer,
        String customerPhone,
        String trackingToken
    ) {
        boolean tokenMatch = TrackingTokenUtils.matchesHash(trackingToken, order.getTrackingTokenHash());
        String normInputPhone = PhoneNormalizer.normalize(customerPhone);
        String normCustomerPhone = PhoneNormalizer.normalize(customer.contactPhone());
        boolean phoneMatch = normInputPhone != null && normInputPhone.equals(normCustomerPhone);
        if (!tokenMatch && !phoneMatch) {
            throw new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập");
        }
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse confirmPayment(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        ConfirmSalePaymentRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = findIdempotentOrder(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, actorUserId, orderId, shop);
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
            holdExpirationService.expireLockedOrderInCurrentTx(order, now);
            throw new ExpiredHoldException("Đơn mua đã quá hạn giữ hàng 30 phút");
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
        recordIdempotencyKey(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, orderId, actorUserId, orderId, now);

        SaleOrderResponse response = loadSingleResponse(saved, shop);
        if (response.customer() != null && response.customer().email() != null && !response.customer().email().isBlank()) {
            String subject = "[" + shop.name() + "] Đã xác nhận thanh toán đơn mua #" + saved.getPublicCode();
            String text = "Đơn mua #" + saved.getPublicCode() + " đã được xác nhận thanh toán (" + saved.getTotalAmount().toPlainString() + " đ).";
            String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(response.customer().name()) + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shopId, "SALE_PAYMENT_CONFIRMED", saved.getId(), response.customer().email(), subject, html, text);
        }
        return response;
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
        SaleOrderResponse response = loadSingleResponse(saved, shop);
        if (response.customer() != null && response.customer().email() != null && !response.customer().email().isBlank()) {
            String subject = "[" + shop.name() + "] Giao hàng hoàn tất đơn mua #" + saved.getPublicCode();
            String text = "Đơn mua #" + saved.getPublicCode() + " đã được giao thành công. Cảm ơn bạn đã mua sắm tại " + shop.name() + ".";
            String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(response.customer().name()) + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shopId, "SALE_COMPLETED", saved.getId(), response.customer().email(), subject, html, text);
        }
        return response;
    }

    @Transactional
    public SaleOrderResponse cancelOrder(UUID shopId, UUID orderId, UUID actorUserId, CancelSaleOrderRequest request) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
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

        Instant now = Instant.now(clock);
        if (order.getStatus() == SaleOrderStatus.PENDING_PAYMENT) {
            for (SaleOrderItemEntity item : items) {
                saleStockApi.releaseReservation(shopId, item.getVariantId(), item.getQuantity());
            }
            order.markCancelled(reason, now);
        } else if (order.getStatus() == SaleOrderStatus.PAID || order.getStatus() == SaleOrderStatus.COMPLETED) {
            tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
            String refundMethod = resolveRefundMethod(
                request != null ? request.refundMethod() : null,
                order.getPaymentMethod()
            );
            for (SaleOrderItemEntity item : items) {
                saleStockApi.restockCancelledSale(shopId, item.getVariantId(), item.getQuantity(), order.getPublicCode(), reason, actorUserId);
            }
            order.markCancelledWithRefund(reason, order.getPaidAmount(), refundMethod, now);
        } else {
            order.markCancelled(reason, now);
        }

        SaleOrderEntity saved = orderRepo.save(order);
        SaleOrderResponse response = loadSingleResponse(saved, shop);
        if (response.customer() != null && response.customer().email() != null && !response.customer().email().isBlank()) {
            String refundNote = saved.getRefundedAmount() != null && saved.getRefundedAmount().compareTo(BigDecimal.ZERO) > 0
                ? " Số tiền hoàn lại: " + saved.getRefundedAmount().toPlainString() + " đ (" + saved.getRefundMethod() + ")."
                : "";
            String subject = "[" + shop.name() + "] Hủy đơn mua #" + saved.getPublicCode();
            String text = "Đơn mua #" + saved.getPublicCode() + " đã bị hủy. Lý do: " + reason + "." + refundNote;
            String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(response.customer().name()) + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shopId, "SALE_CANCELLED", saved.getId(), response.customer().email(), subject, html, text);
        }
        return response;
    }

    private String resolveRefundMethod(String requestedMethod, String originalPaymentMethod) {
        if (requestedMethod == null || requestedMethod.isBlank()) {
            return "BANK_TRANSFER".equalsIgnoreCase(originalPaymentMethod) ? "BANK_TRANSFER" : "CASH";
        }
        String normalized = requestedMethod.trim().toUpperCase(Locale.ROOT);
        if (!"CASH".equals(normalized) && !"BANK_TRANSFER".equals(normalized)) {
            throw new BusinessRuleException("INVALID_REFUND_METHOD", "Phương thức hoàn tiền chỉ hỗ trợ CASH hoặc BANK_TRANSFER.");
        }
        return normalized;
    }

    @Transactional(readOnly = true)
    public List<SaleOrderResponse> listShopOrders(UUID shopId, UUID actorUserId, String statusFilter, String search) {
        return listShopOrders(shopId, actorUserId, statusFilter, search, null, null, null);
    }

    @Transactional(readOnly = true)
    public List<SaleOrderResponse> listShopOrders(
        UUID shopId,
        UUID actorUserId,
        String statusFilter,
        String search,
        UUID customerId,
        Integer page,
        Integer size
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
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
        UUID actorUserId,
        UUID targetOrderId,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        String trimmed = validateIdempotencyKey(idempotencyKey);
        return idempotencyRepo.findById(new SaleIdempotencyKeyId(shopId, operation, trimmed))
            .map(k -> {
                if ((k.getActorUserId() != null || actorUserId != null) && !Objects.equals(k.getActorUserId(), actorUserId)) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key đã được sử dụng bởi tài khoản khác.");
                }
                if (targetOrderId != null && k.getTargetOrderId() != null && !Objects.equals(k.getTargetOrderId(), targetOrderId)) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key đã được sử dụng cho đơn hàng khác.");
                }
                return orderRepo.findByShopIdAndId(shopId, k.getOrderId())
                    .map(o -> loadSingleResponse(o, shop))
                    .orElse(null);
            });
    }

    private void recordIdempotencyKey(
        UUID shopId,
        String operation,
        String key,
        UUID orderId,
        UUID actorUserId,
        UUID targetOrderId,
        Instant now
    ) {
        if (key == null || key.isBlank()) {
            return;
        }
        String trimmed = validateIdempotencyKey(key);
        try {
            idempotencyRepo.saveAndFlush(new SaleIdempotencyKeyEntity(
                shopId, operation, trimmed, orderId, actorUserId, targetOrderId, now
            ));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Yêu cầu trùng lặp đang được xử lý, vui lòng thử lại.");
        }
    }

    private String validateIdempotencyKey(String key) {
        String trimmed = key.trim();
        if (trimmed.length() > 80) {
            throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key tối đa 80 ký tự.");
        }
        return trimmed;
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
        return toResponse(order, items, customer, shop, null);
    }

    private SaleOrderResponse toResponse(
        SaleOrderEntity order,
        List<SaleOrderItemEntity> items,
        CustomerDirectoryApi.CustomerInfo customer,
        ShopDirectory.ShopOperationalInfo shop,
        String trackingToken
    ) {
        return new SaleOrderResponse(
            order.getId(),
            order.getShopId(),
            shop != null ? shop.slug() : null,
            shop != null ? shop.name() : null,
            shop != null ? shop.bankAccountInfo() : null,
            order.getPublicCode(),
            trackingToken,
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
            order.getRefundedAmount(),
            order.getRefundedAt(),
            order.getRefundMethod(),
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

    private static String normalizeStorefrontPaymentMethod(String raw) {
        String candidate = trimOrNull(raw);
        if (candidate == null) {
            return "BANK_TRANSFER";
        }
        String upper = candidate.toUpperCase(Locale.ROOT);
        if (!"BANK_TRANSFER".equals(upper) && !"COD".equals(upper)) {
            throw new BusinessRuleException("INVALID_PAYMENT_METHOD", "Phương thức thanh toán online phải là BANK_TRANSFER hoặc COD");
        }
        return upper;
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

    private static String escapeHtml(String raw) {
        if (raw == null) return "";
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }

    private static String generatePublicCode() {
        StringBuilder sb = new StringBuilder("DXM-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
