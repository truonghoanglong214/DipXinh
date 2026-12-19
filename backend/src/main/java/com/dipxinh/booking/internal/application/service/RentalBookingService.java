package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.booking.internal.domain.OrderChannel;
import com.dipxinh.booking.internal.domain.RentalHoldStage;
import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyEntity;
import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyId;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataOrderIdempotencyKeyRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.booking.internal.web.dto.*;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.finance.api.RentalFinanceApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.notification.api.ShopNotificationApi;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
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
public class RentalBookingService {

    private static final int HOLD_MINUTES = 15;
    private static final int MAX_PENDING_ORDERS_PER_PHONE = 2;
    private static final long FREE_CANCEL_HOURS_BEFORE_PICKUP = 48L;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SlidingWindowIpRateLimiter guestRateLimiter =
        new SlidingWindowIpRateLimiter(15, Duration.ofMinutes(10));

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
    private final EmailOutboxApi emailOutboxApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final SpringDataCustomerProfileRepository customerRepo;
    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final SpringDataOrderIdempotencyKeyRepository idempotencyRepo;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String publicUrl;

    public RentalBookingService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        RentalStockApi rentalStockApi,
        RentalFinanceApi rentalFinanceApi,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        CustomerDirectoryApi customerDirectoryApi,
        SpringDataCustomerProfileRepository customerRepo,
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        SpringDataOrderIdempotencyKeyRepository idempotencyRepo,
        JdbcTemplate jdbcTemplate,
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
        this.emailOutboxApi = emailOutboxApi;
        this.customerDirectoryApi = customerDirectoryApi;
        this.customerRepo = customerRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
    }

    @Transactional
    public RentalOrderResponse createStorefrontOrder(
        String shopSlug,
        UUID userId,
        CreateStorefrontRentalOrderRequest request,
        String idempotencyKey
    ) {
        return createStorefrontOrder(shopSlug, userId, request, idempotencyKey, null);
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

        Optional<RentalOrderResponse> replay = findIdempotentOrder(shop.id(), "CREATE_STOREFRONT", idempotencyKey, userId, null, shop);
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
            guestRateLimiter.enforce(
                clientIp,
                now,
                "TOO_MANY_RENTAL_REQUESTS",
                "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút."
            );
        }

        String normalizedPhone = PhoneNormalizer.normalize(request.customerPhone());
        long activePendingCount = orderRepo.countActivePendingByShopIdAndNormalizedPhone(shop.id(), normalizedPhone, now);
        if (activePendingCount >= MAX_PENDING_ORDERS_PER_PHONE) {
            throw new TooManyRequestsException(
                "TOO_MANY_PENDING_ORDERS",
                "Số điện thoại này đang có " + activePendingCount + " đơn thuê chờ thanh toán tại cửa hàng. Vui lòng hoàn tất hoặc hủy đơn cũ trước khi đặt thêm."
            );
        }

        CustomerDirectoryApi.CustomerInfo customerInfo = userId != null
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
        CustomerProfileEntity customer = loadCustomer(customerInfo.id());

        List<OrderLineSpec> lines = request.items().stream()
            .map(i -> new OrderLineSpec(i.variantId(), i.quantity()))
            .toList();

        RentalOrderResponse created = createOrderCore(
            new CreateOrderCommand(
                shop,
                customer,
                OrderChannel.STOREFRONT,
                request.pickupAt(),
                request.returnDueAt(),
                request.pickupMethod(),
                request.returnMethod(),
                request.deliveryAddress(),
                null,
                request.alterationNote(),
                lines,
                true,
                false,
                "BANK_TRANSFER",
                userId
            ),
            idempotencyKey
        );

        recordIdempotencyKey(shop.id(), "CREATE_STOREFRONT", idempotencyKey, created.id(), userId, created.id());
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

        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        Optional<RentalOrderResponse> replay = findIdempotentOrder(shopId, "CREATE_WALK_IN", idempotencyKey, actorUserId, null, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        CustomerDirectoryApi.CustomerInfo customerInfo = customerDirectoryApi.findOrCreateWalkInCustomer(
            shopId,
            request.customerName(),
            request.customerPhone(),
            request.customerEmail()
        );
        CustomerProfileEntity customer = loadCustomer(customerInfo.id());

        List<OrderLineSpec> lines = request.items().stream()
            .map(i -> new OrderLineSpec(i.variantId(), i.quantity()))
            .toList();

        RentalOrderResponse created = createOrderCore(
            new CreateOrderCommand(
                shop,
                customer,
                OrderChannel.IN_STORE_POS,
                request.pickupAt(),
                request.returnDueAt(),
                request.pickupMethod(),
                request.returnMethod(),
                request.deliveryAddress(),
                request.deliveryFee(),
                request.alterationNote(),
                lines,
                false,
                request.advancePaidImmediately(),
                request.paymentMethod(),
                actorUserId
            ),
            idempotencyKey
        );

        recordIdempotencyKey(shopId, "CREATE_WALK_IN", idempotencyKey, created.id(), actorUserId, created.id());
        return created;
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse reportTransfer(UUID orderId, UUID userId, ReportTransferRequest request) {
        RentalOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));

        CustomerProfileEntity customer = customerRepo.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy thông tin khách hàng"));

        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn thuê này");
        }

        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(order.getShopId());
        String proofRef = request != null && request.transferProofRef() != null
            ? request.transferProofRef().trim()
            : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional(readOnly = true)
    public RentalOrderResponse trackPublicOrder(String shopSlug, PublicTrackOrderRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shop.id(), request.publicCode().trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = loadCustomer(order.getCustomerId());
        verifyPublicOrderAccess(order, customer, request.customerPhone(), request.trackingToken());
        return toResponse(order, customer, shop);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse reportPublicTransfer(String shopSlug, String publicCode, PublicReportTransferRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = loadCustomer(order.getCustomerId());
        verifyPublicOrderAccess(
            order,
            customer,
            request != null ? request.customerPhone() : null,
            request != null ? request.trackingToken() : null
        );
        String proofRef = request != null && request.transferProofRef() != null
            ? request.transferProofRef().trim()
            : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional
    public RentalOrderResponse cancelPublicPendingOrder(String shopSlug, String publicCode, PublicCancelOrderRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = loadCustomer(order.getCustomerId());
        verifyPublicOrderAccess(
            order,
            customer,
            request != null ? request.customerPhone() : null,
            request != null ? request.trackingToken() : null
        );
        String reason = request != null && request.reason() != null && !request.reason().isBlank()
            ? request.reason().trim()
            : "Khách tự hủy đơn chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, reason);
    }

    @Transactional
    public RentalOrderResponse cancelMyPendingOrder(UUID orderId, UUID userId, String reason) {
        RentalOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        CustomerProfileEntity customer = loadCustomer(order.getCustomerId());
        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn thuê này");
        }
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(order.getShopId());
        String finalReason = reason != null && !reason.isBlank() ? reason.trim() : "Khách tự hủy đơn chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, finalReason);
    }

    private RentalOrderResponse reportTransferCore(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop,
        String proofRef
    ) {
        Instant now = Instant.now(clock);

        if (order.getStatus() == RentalOrderStatus.PENDING_PAYMENT && order.getHoldStage() == RentalHoldStage.AWAITING_VERIFICATION) {
            return toResponse(order, customer, shop);
        }

        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT || order.getHoldStage() != RentalHoldStage.AWAITING_TRANSFER) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn thuê không ở trạng thái chờ báo chuyển khoản");
        }

        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            order.expire(now);
            orderRepo.save(order);
            throw new ExpiredHoldException("Thời gian giữ chỗ 15 phút đã hết hạn, vui lòng đặt lại đơn mới");
        }

        order.reportTransfer(proofRef, now);
        RentalOrderEntity saved = orderRepo.save(order);
        shopNotificationApi.notifyShopStaff(
            shop.id(),
            "RENTAL_TRANSFER_REPORTED",
            saved.getId(),
            Map.of(
                "title", "Báo chuyển khoản đơn thuê #" + saved.getPublicCode(),
                "message", customer.getContactName() + " đã báo chuyển khoản cọc giữ chỗ" + (proofRef != null ? " (" + proofRef + ")" : "") + ".",
                "orderId", saved.getId().toString(),
                "publicCode", saved.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders"
            )
        );
        return toResponse(saved, customer, shop);
    }

    private RentalOrderResponse cancelPendingOrderCore(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop,
        String reason
    ) {
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT) {
            throw new ConflictException(
                "INVALID_ORDER_STATE",
                "Chỉ có thể tự hủy đơn khi đang ở trạng thái chờ thanh toán cọc."
            );
        }
        Instant now = Instant.now(clock);
        order.cancel(reason, now);
        RentalOrderEntity saved = orderRepo.save(order);
        return toResponse(saved, customer, shop);
    }

    private void recordAuditLog(
        UUID shopId,
        UUID actorUserId,
        String action,
        String aggregateType,
        UUID aggregateId,
        Map<String, Object> beforeData,
        Map<String, Object> afterData
    ) {
        try {
            String beforeJson = beforeData != null ? objectMapper.writeValueAsString(beforeData) : null;
            String afterJson = afterData != null ? objectMapper.writeValueAsString(afterData) : null;
            jdbcTemplate.update(
                """
                INSERT INTO audit_logs (
                    shop_id, actor_user_id, action, aggregate_type, aggregate_id,
                    before_data, after_data, occurred_at
                )
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), now())
                """,
                shopId,
                actorUserId,
                action,
                aggregateType,
                aggregateId,
                beforeJson,
                afterJson
            );
        } catch (Exception ignored) {
            // Audit log serialization fallback
        }
    }

    private void verifyPublicOrderAccess(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        String customerPhone,
        String trackingToken
    ) {
        boolean tokenMatch = TrackingTokenUtils.matchesHash(trackingToken, order.getTrackingTokenHash());
        String normInputPhone = PhoneNormalizer.normalize(customerPhone);
        String normCustomerPhone = customer.getNormalizedPhone() != null
            ? customer.getNormalizedPhone()
            : PhoneNormalizer.normalize(customer.getContactPhone());
        boolean phoneMatch = normInputPhone != null && normInputPhone.equals(normCustomerPhone);
        if (!tokenMatch && !phoneMatch) {
            throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập");
        }
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse confirmAdvance(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        ConfirmAdvanceRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = findIdempotentOrder(shopId, "CONFIRM_ADVANCE", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể xác nhận cọc cho đơn đang chờ thanh toán");
        }

        Instant now = Instant.now(clock);
        if (order.getHoldStage() == RentalHoldStage.AWAITING_TRANSFER
            && order.getHoldExpiresAt() != null
            && !now.isBefore(order.getHoldExpiresAt())) {
            order.expire(now);
            orderRepo.save(order);
            throw new ExpiredHoldException("Đơn giữ chỗ đã quá hạn 15 phút");
        }

        BigDecimal advanceAmount = order.getAdvanceRequired();
        order.confirmAdvance(advanceAmount, now);
        RentalOrderEntity saved = orderRepo.save(order);

        String method = request != null && request.paymentMethod() != null
            ? validatePaymentMethod(request.paymentMethod())
            : "BANK_TRANSFER";
        String extRef = request != null && request.externalReference() != null
            ? request.externalReference()
            : order.getTransferProofRef();
        String txKey = effectiveKey(idempotencyKey, orderId, "CONFIRM_ADVANCE");

        rentalFinanceApi.recordAdvancePayment(shopId, orderId, advanceAmount, method, extRef, actorUserId, txKey);
        recordIdempotencyKey(shopId, "CONFIRM_ADVANCE", idempotencyKey, orderId, actorUserId, orderId);
        CustomerProfileEntity customer = loadCustomer(saved.getCustomerId());
        enqueueCustomerEmail(
            shopId,
            "RENTAL_ADVANCE_CONFIRMED",
            saved.getId(),
            customer,
            "[" + shop.name() + "] Đã xác nhận cọc đơn thuê #" + saved.getPublicCode(),
            "Cửa hàng " + shop.name() + " đã xác nhận nhận cọc " + advanceAmount.toPlainString() + " đ cho đơn thuê #" + saved.getPublicCode() + ". Đơn của bạn đã chuyển sang trạng thái ĐÃ XÁC NHẬN."
        );
        return toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse handoverOrder(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        HandoverOrderRequest request,
        String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = findIdempotentOrder(shopId, "HANDOVER", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể giao đồ cho đơn đã xác nhận cọc");
        }

        BigDecimal totalRentalDue = order.getRentalAmount().add(order.getDeliveryFee());
        BigDecimal remainingRental = totalRentalDue.subtract(order.getAdvancePaid()).max(BigDecimal.ZERO);
        BigDecimal depositCollected = request != null && request.depositCollected() != null
            ? request.depositCollected().setScale(2, RoundingMode.HALF_UP)
            : order.getDepositRequired();

        if (depositCollected.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_DEPOSIT", "Tiền cọc thế chân không được âm");
        }
        if (depositCollected.compareTo(order.getDepositRequired()) < 0) {
            throw new BusinessRuleException("INSUFFICIENT_DEPOSIT", "Phải thu đủ 100% tiền cọc thế chân (" + order.getDepositRequired().toPlainString() + " đ) trước khi giao đồ");
        }

        String checklistJson = request != null && request.accessoriesChecklist() != null
            ? serializeChecklist(request.accessoriesChecklist())
            : null;
        Instant now = Instant.now(clock);

        List<RentalOrderItemEntity> orderItems = itemRepo.findAllByShopIdAndOrderId(shopId, orderId);
        List<HandoverOrderRequest.ItemUnitSelection> requestedSelections =
            request != null && request.unitAssignments() != null ? request.unitAssignments() : List.of();
        List<RentalStockApi.ItemUnitAssignmentCommand> unitCommands = orderItems.stream()
            .map(item -> {
                List<UUID> selectedUnitIds = requestedSelections.stream()
                    .filter(s -> (s.orderItemId() != null && s.orderItemId().equals(item.getId()))
                        || (s.orderItemId() == null && s.variantId() != null && s.variantId().equals(item.getVariantId())))
                    .findFirst()
                    .map(HandoverOrderRequest.ItemUnitSelection::rentalUnitIds)
                    .orElse(List.of());
                return new RentalStockApi.ItemUnitAssignmentCommand(
                    item.getId(),
                    item.getVariantId(),
                    item.getQuantity(),
                    selectedUnitIds
                );
            })
            .toList();
        rentalStockApi.assignUnitsForHandover(shopId, orderId, actorUserId, unitCommands);

        order.handover(totalRentalDue, depositCollected, checklistJson, actorUserId, now);
        RentalOrderEntity saved = orderRepo.save(order);

        String method = request != null && request.paymentMethod() != null
            ? validatePaymentMethod(request.paymentMethod())
            : "CASH";
        String txKey = effectiveKey(idempotencyKey, orderId, "HANDOVER");

        rentalFinanceApi.recordHandoverCollection(shopId, orderId, remainingRental, depositCollected, method, actorUserId, txKey);
        recordIdempotencyKey(shopId, "HANDOVER", idempotencyKey, orderId, actorUserId, orderId);
        return toResponse(saved, loadCustomer(saved.getCustomerId()), shop);
    }

    @Transactional
    public RentalOrderResponse returnAndSettleOrder(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        ReturnAndSettleRequest request,
        String idempotencyKey
    ) {
        ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = findIdempotentOrder(shopId, "RETURN_SETTLE", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.IN_PROGRESS) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể nhận trả và tất toán đơn đang thuê (IN_PROGRESS)");
        }

        List<RentalOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(shopId, orderId);
        Instant now = Instant.now(clock);

        BigDecimal suggestedLateFee = calculateSuggestedLateFee(order, items, shop.lateReturnGraceMinutes(), now);
        BigDecimal lateFee = request != null && request.lateFee() != null
            ? request.lateFee().setScale(2, RoundingMode.HALF_UP)
            : suggestedLateFee;
        BigDecimal damageFee = request != null && request.damageFee() != null
            ? request.damageFee().setScale(2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (lateFee.compareTo(BigDecimal.ZERO) < 0 || damageFee.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_FEE", "Phí trễ hạn và phí hư hỏng không được âm");
        }

        if (lateFee.compareTo(suggestedLateFee) < 0) {
            if (!actorRole.hasAtLeast(ShopRoleCode.MANAGER)) {
                throw new ForbiddenException("MANAGER_REQUIRED", "Chỉ Quản lý hoặc Chủ cửa hàng mới được miễn hoặc giảm phí trả trễ");
            }
            recordAuditLog(
                shopId,
                actorUserId,
                "RENTAL_WAIVE_LATE_FEE",
                "RENTAL_ORDER",
                orderId,
                Map.of("suggestedLateFee", suggestedLateFee.toPlainString()),
                Map.of("lateFee", lateFee.toPlainString())
            );
        }

        BigDecimal totalPenalty = lateFee.add(damageFee);
        BigDecimal depositCollected = order.getDepositCollected();
        BigDecimal depositRefunded = depositCollected.subtract(totalPenalty).max(BigDecimal.ZERO);
        BigDecimal extraChargeCollected = totalPenalty.subtract(depositCollected).max(BigDecimal.ZERO);

        String checklistJson = request != null && request.accessoriesChecklist() != null
            ? serializeChecklist(request.accessoriesChecklist())
            : null;
        String note = request != null ? request.settlementNote() : null;
        Instant newBlockEndAt = now.plus(shop.postReturnBufferHours(), ChronoUnit.HOURS);

        order.returnAndSettle(
            lateFee,
            damageFee,
            depositRefunded,
            extraChargeCollected,
            note,
            checklistJson,
            actorUserId,
            now,
            newBlockEndAt
        );
        RentalOrderEntity saved = orderRepo.save(order);

        List<RentalStockApi.UnitReturnOutcome> unitOutcomes = request != null && request.unitOutcomes() != null
            ? request.unitOutcomes().stream()
                .map(o -> new RentalStockApi.UnitReturnOutcome(o.rentalUnitId(), o.returnCondition(), o.notes()))
                .toList()
            : List.of();
        boolean anyCleaning = rentalStockApi.releaseUnitsOnReturn(shopId, orderId, newBlockEndAt, unitOutcomes);
        if (!anyCleaning || shop.postReturnBufferHours() <= 0) {
            saved.releaseBufferEarly(now);
            saved = orderRepo.save(saved);
        }

        String method = request != null ? request.refundMethod() : "CASH";
        String extraChargeMethod = request != null && request.extraChargeMethod() != null && !request.extraChargeMethod().isBlank()
            ? request.extraChargeMethod()
            : "CASH";
        String txKey = effectiveKey(idempotencyKey, orderId, "RETURN_SETTLE");

        rentalFinanceApi.recordReturnSettlement(
            shopId,
            orderId,
            lateFee,
            damageFee,
            depositRefunded,
            extraChargeCollected,
            method,
            extraChargeMethod,
            actorUserId,
            txKey
        );
        recordIdempotencyKey(shopId, "RETURN_SETTLE", idempotencyKey, orderId, actorUserId, orderId);
        CustomerProfileEntity customer = loadCustomer(saved.getCustomerId());
        enqueueCustomerEmail(
            shopId,
            "RENTAL_SETTLED",
            saved.getId(),
            customer,
            "[" + shop.name() + "] Biên nhận trả đồ & tất toán đơn #" + saved.getPublicCode(),
            "Đơn thuê #" + saved.getPublicCode() + " đã hoàn tất trả đồ. Phí trễ: " + lateFee.toPlainString()
                + " đ, Phí hỏng: " + damageFee.toPlainString() + " đ, Hoàn cọc: " + depositRefunded.toPlainString()
                + " đ, Đóng bù thêm: " + extraChargeCollected.toPlainString() + " đ."
        );
        return toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse releaseBufferEarly(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        RentalOrderEntity order = lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.COMPLETED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể mở kho sớm cho đơn đã hoàn tất trả đồ");
        }

        if (order.getBufferReleasedAt() != null) {
            return toResponse(order, loadCustomer(order.getCustomerId()), shop);
        }

        Instant now = Instant.now(clock);
        if (order.getBlockEndAt() != null && order.getBlockEndAt().isAfter(now)) {
            order.releaseBufferEarly(now);
            order = orderRepo.save(order);
        }
        rentalStockApi.releaseOrderUnitsFromCleaning(shopId, orderId);
        return toResponse(order, loadCustomer(order.getCustomerId()), shop);
    }

    @Transactional
    public RentalOrderResponse cancelOrder(UUID shopId, UUID orderId, UUID actorUserId, CancelOrderRequest request) {
        ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        RentalOrderEntity order = lockOrderForShop(shopId, orderId);

        if (order.getStatus() == RentalOrderStatus.CANCELLED || order.getStatus() == RentalOrderStatus.EXPIRED) {
            return toResponse(order, loadCustomer(order.getCustomerId()), shop);
        }
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT && order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Không thể hủy đơn đã giao đồ hoặc đã hoàn tất");
        }
        if (order.getStatus() == RentalOrderStatus.CONFIRMED && !actorRole.hasAtLeast(ShopRoleCode.MANAGER)) {
            throw new ForbiddenException("MANAGER_REQUIRED", "Chỉ Quản lý hoặc Chủ cửa hàng mới được hủy đơn thuê đã xác nhận cọc");
        }

        Instant now = Instant.now(clock);
        boolean eligibleForFreeCancel = Duration.between(now, order.getPickupAt()).toHours() >= FREE_CANCEL_HOURS_BEFORE_PICKUP;
        if (request != null && request.refundAdvance() != null && request.refundAdvance() != eligibleForFreeCancel) {
            if (!actorRole.hasAtLeast(ShopRoleCode.MANAGER)) {
                throw new ForbiddenException("MANAGER_REQUIRED", "Chỉ Quản lý hoặc Chủ cửa hàng mới được ghi đè quy tắc hoàn cọc 48 giờ");
            }
        }
        boolean shouldRefund = order.getAdvancePaid().compareTo(BigDecimal.ZERO) > 0
            && (request != null && request.refundAdvance() != null ? request.refundAdvance() : eligibleForFreeCancel);

        if (shouldRefund) {
            String refundMethod = request != null ? request.refundMethod() : "BANK_TRANSFER";
            rentalFinanceApi.recordAdvanceRefund(
                shopId,
                orderId,
                order.getAdvancePaid(),
                refundMethod,
                actorUserId,
                effectiveKey(null, orderId, "CANCEL_REFUND")
            );
        }

        String reason = request != null && request.reason() != null ? request.reason().trim() : null;
        order.cancel(reason, now);
        RentalOrderEntity saved = orderRepo.save(order);
        CustomerProfileEntity customer = loadCustomer(saved.getCustomerId());
        String refundNotice = shouldRefund
            ? " Tiền cọc " + saved.getAdvancePaid().toPlainString() + " đ đã được ghi nhận hoàn lại."
            : (saved.getAdvancePaid().compareTo(BigDecimal.ZERO) > 0
                ? " Tiền cọc giữ lịch không được hoàn theo quy định hủy đơn."
                : "");
        enqueueCustomerEmail(
            shopId,
            "RENTAL_CANCELLED",
            saved.getId(),
            customer,
            "[" + shop.name() + "] Hủy đơn thuê #" + saved.getPublicCode(),
            "Đơn thuê #" + saved.getPublicCode() + " đã bị hủy."
                + (reason != null && !reason.isBlank() ? " Lý do: " + reason + "." : "")
                + refundNotice
        );
        return toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse rejectTransfer(UUID shopId, UUID orderId, UUID actorUserId, String reason) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        RentalOrderEntity order = lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể từ chối chứng từ khi đơn đang chờ thanh toán cọc.");
        }

        String finalReason = reason != null && !reason.isBlank()
            ? reason.trim()
            : "Chứng từ chuyển khoản chưa hợp lệ hoặc chưa nhận được tiền";
        Instant now = Instant.now(clock);
        order.cancel(finalReason, now);
        RentalOrderEntity saved = orderRepo.save(order);

        recordAuditLog(
            shopId,
            actorUserId,
            "RENTAL_REJECT_TRANSFER",
            "RENTAL_ORDER",
            orderId,
            Map.of("status", "PENDING_PAYMENT"),
            Map.of("status", "CANCELLED", "reason", finalReason)
        );

        CustomerProfileEntity customer = loadCustomer(saved.getCustomerId());
        enqueueCustomerEmail(
            shopId,
            "RENTAL_TRANSFER_REJECTED",
            saved.getId(),
            customer,
            "[" + shop.name() + "] Chứng từ chuyển khoản đơn #" + saved.getPublicCode() + " chưa được xác nhận",
            "Đơn thuê #" + saved.getPublicCode() + " đã bị hủy do chứng từ chuyển khoản chưa hợp lệ. Lý do: " + finalReason + "."
        );
        return toResponse(saved, customer, shop);
    }

    @Transactional(readOnly = true)
    public List<RentalOrderResponse> listShopOrders(UUID shopId, UUID actorUserId, String statusFilter, String search) {
        return listShopOrders(shopId, actorUserId, statusFilter, search, null, null, null);
    }

    @Transactional(readOnly = true)
    public List<RentalOrderResponse> listShopOrders(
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

        List<RentalOrderEntity> orders;
        if (statusFilter != null && !statusFilter.isBlank()) {
            RentalOrderStatus parsedStatus = parseStatus(statusFilter);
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
        ShopDirectory.ShopOperationalInfo shop = loadShopOperationalInfo(shopId);
        RentalOrderEntity order = orderRepo.findByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        return toResponse(order, loadCustomer(order.getCustomerId()), shop);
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
                return buildResponse(order, customerById.get(order.getCustomerId()), items, shop, now, null);
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public RentalOrderResponse getMyOrderDetail(UUID orderId, UUID userId) {
        RentalOrderEntity order = orderRepo.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        CustomerProfileEntity customer = loadCustomer(order.getCustomerId());
        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền xem đơn thuê này");
        }
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(order.getShopId()).orElse(null);
        return toResponse(order, customer, shop);
    }

    @Transactional(readOnly = true)
    public List<CustomerSummaryResponse> searchCustomers(UUID shopId, UUID actorUserId, String query) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        String q = query != null ? query.trim() : "";
        return customerRepo.searchByShopId(shopId, q).stream()
            .map(this::toCustomerSummary)
            .toList();
    }

    @Transactional
    public CustomerSummaryResponse updateCustomerProfile(
        UUID shopId,
        UUID customerId,
        UUID actorUserId,
        UpdateCustomerRequest request
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        if (!PhoneNormalizer.isValidVnPhone(request.contactPhone())) {
            throw new BusinessRuleException("INVALID_PHONE_NUMBER", "Số điện thoại không hợp lệ.");
        }
        String riskFlag = normalizeRiskFlag(request.riskFlag());
        String measurements = request.measurements() != null && !request.measurements().isBlank()
            ? validateMeasurementsJson(request.measurements())
            : null;

        CustomerProfileEntity customer = customerRepo.findById(customerId)
            .filter(c -> shopId.equals(c.getShopId()))
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy hồ sơ khách hàng"));

        customer.updateCrmProfile(
            request.contactName(),
            request.contactPhone(),
            request.contactEmail(),
            measurements,
            request.crmNotes(),
            riskFlag,
            Instant.now(clock)
        );
        CustomerProfileEntity saved = customerRepo.save(customer);
        return toCustomerSummary(saved);
    }

    private CustomerSummaryResponse toCustomerSummary(CustomerProfileEntity c) {
        return new CustomerSummaryResponse(
            c.getId(),
            c.getUserId(),
            c.getContactName(),
            c.getContactPhone(),
            c.getContactEmail(),
            c.getMeasurements(),
            c.getCrmNotes(),
            c.getRiskFlag()
        );
    }

    private String normalizeRiskFlag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("NONE", "VIP", "WATCHLIST", "BLACKLIST").contains(normalized)) {
            throw new BusinessRuleException("INVALID_RISK_FLAG", "Nhãn khách hàng chỉ hỗ trợ NONE, VIP, WATCHLIST hoặc BLACKLIST.");
        }
        return normalized;
    }

    private String validateMeasurementsJson(String raw) {
        try {
            objectMapper.readTree(raw);
            return raw;
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_JSON", "Số đo phải là chuỗi JSON hợp lệ.");
        }
    }

    // -------------------------------------------------------------------------
    // Core booking & concurrency-safe stock locking
    // -------------------------------------------------------------------------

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
        String pickupMethod = normalizePickupMethod(cmd.pickupMethod());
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

        // 1. Validate catalog items & resolve pricing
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

        // 2. Acquire row-level FOR UPDATE lock on rental_stock in sorted UUID order
        Map<UUID, Integer> usableByVariant = new LinkedHashMap<>();
        for (UUID variantId : qtyByVariant.keySet()) {
            usableByVariant.put(variantId, rentalStockApi.lockAndGetUsableQuantity(shopId, variantId));
        }

        // 3. Release expired 15-minute holds before checking overlap concurrency
        orderRepo.expireStaleHolds(shopId, now);

        // 4. Verify peak concurrent availability across [pickupAt, returnDueAt + bufferHours)
        BigDecimal totalRentalAmount = BigDecimal.ZERO;
        BigDecimal totalDepositRequired = BigDecimal.ZERO;
        List<AccessoryCheckItem> checklist = new ArrayList<>();
        List<RentalOrderItemEntity> pendingItems = new ArrayList<>();

        for (var entry : qtyByVariant.entrySet()) {
            UUID variantId = entry.getKey();
            int reqQty = entry.getValue();
            CatalogQueryApi.VariantCatalogInfo info = variantMap.get(variantId);

            int usableQty = usableByVariant.getOrDefault(variantId, 0);
            int peakBookedQty = rentalStockApi.computePeakBookedQuantity(
                shopId,
                variantId,
                cmd.pickupAt(),
                blockEndAt,
                bufferHours
            );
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
                shopId,
                null,
                variantId,
                info.productId(),
                info.productTitle(),
                info.variantSku(),
                info.sizeLabel(),
                info.colorLabel(),
                reqQty,
                pricing.unitRentalAmount(),
                info.rentalBasePrice(),
                info.rentalBaseDays(),
                info.rentalExtraDayPrice(),
                info.securityDepositAmount(),
                pricing.lineRentalTotal(),
                pricing.lineDepositTotal()
            ));

            checklist.addAll(parseProductAccessories(info.includedAccessories(), reqQty));
        }

        BigDecimal deliveryFee = resolveDeliveryFee(cmd, totalRentalAmount);
        BigDecimal totalBill = totalRentalAmount.add(deliveryFee);
        BigDecimal advanceRequired = totalBill
            .multiply(new BigDecimal("0.30"))
            .setScale(0, RoundingMode.HALF_UP)
            .setScale(2, RoundingMode.HALF_UP);

        String returnMethod = normalizeReturnMethod(cmd.returnMethod());
        Instant holdExpiresAt = cmd.confirmAdvanceImmediately() ? null : now.plus(HOLD_MINUTES, ChronoUnit.MINUTES);

        RentalOrderEntity order = new RentalOrderEntity(
            shopId,
            cmd.customer().getId(),
            generatePublicCode(),
            cmd.channel(),
            holdExpiresAt,
            cmd.pickupAt(),
            cmd.returnDueAt(),
            blockEndAt,
            pickupMethod,
            returnMethod,
            cmd.deliveryAddress(),
            deliveryFee,
            cmd.alterationNote(),
            serializeChecklist(checklist),
            totalRentalAmount,
            advanceRequired,
            totalDepositRequired,
            now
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
                shopId,
                savedOrder.getId(),
                item.getVariantId(),
                item.getProductId(),
                item.getProductTitle(),
                item.getVariantSku(),
                item.getSizeLabel(),
                item.getColorLabel(),
                item.getQuantity(),
                item.getAgreedUnitPrice(),
                item.getRentalBasePrice(),
                item.getRentalBaseDays(),
                item.getRentalExtraDayPrice(),
                item.getDepositPerUnit(),
                item.getLineRentalTotal(),
                item.getLineDepositTotal()
            ));
        }

        if (cmd.confirmAdvanceImmediately()) {
            rentalFinanceApi.recordAdvancePayment(
                shopId,
                savedOrder.getId(),
                advanceRequired,
                cmd.paymentMethod(),
                null,
                cmd.actorUserId(),
                effectiveKey(idempotencyKey, savedOrder.getId(), "WALK_IN_ADVANCE")
            );
        }

        if (cmd.channel() == OrderChannel.STOREFRONT) {
            String trackUrl = publicUrl + "/shop/" + cmd.shop().slug() + "/track?code="
                + savedOrder.getPublicCode() + "&token=" + rawTrackingToken;
            enqueueCustomerEmail(
                shopId,
                "RENTAL_ORDER_CREATED",
                savedOrder.getId(),
                cmd.customer(),
                "[" + cmd.shop().name() + "] Giữ chỗ đơn thuê #" + savedOrder.getPublicCode(),
                "Đơn thuê #" + savedOrder.getPublicCode() + " đang được giữ chỗ trong 15 phút. Số tiền cọc đặt trước 30%: "
                    + advanceRequired.toPlainString() + " đ. Vui lòng chuyển khoản và xác nhận tại: " + trackUrl
            );
        }

        return toResponse(savedOrder, cmd.customer(), cmd.shop(), rawTrackingToken);
    }

    private void enqueueCustomerEmail(
        UUID shopId,
        String eventType,
        UUID orderId,
        CustomerProfileEntity customer,
        String subject,
        String bodyText
    ) {
        if (customer == null || customer.getContactEmail() == null || customer.getContactEmail().isBlank()) {
            return;
        }
        String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(customer.getContactName()) + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(bodyText) + "</p>";
        emailOutboxApi.enqueueEmail(shopId, eventType, orderId, customer.getContactEmail(), subject, html, bodyText);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ShopDirectory.ShopOperationalInfo loadShopOperationalInfo(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    private RentalOrderEntity lockOrderForShop(UUID shopId, UUID orderId) {
        return orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
    }

    private CustomerProfileEntity loadCustomer(UUID customerId) {
        return customerRepo.findById(customerId)
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy thông tin khách hàng"));
    }

    private Optional<RentalOrderResponse> findIdempotentOrder(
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
        return idempotencyRepo.findById(new OrderIdempotencyKeyId(shopId, operation, trimmed))
            .map(key -> {
                if ((key.getActorUserId() != null || actorUserId != null) && !Objects.equals(key.getActorUserId(), actorUserId)) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key đã được sử dụng bởi tài khoản khác.");
                }
                if (targetOrderId != null && key.getTargetOrderId() != null && !Objects.equals(key.getTargetOrderId(), targetOrderId)) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Idempotency-Key đã được sử dụng cho đơn thuê khác.");
                }
                return orderRepo.findByShopIdAndId(shopId, key.getOrderId())
                    .map(order -> toResponse(order, loadCustomer(order.getCustomerId()), shop))
                    .orElse(null);
            });
    }

    private void recordIdempotencyKey(
        UUID shopId,
        String operation,
        String idempotencyKey,
        UUID orderId,
        UUID actorUserId,
        UUID targetOrderId
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String trimmed = validateIdempotencyKey(idempotencyKey);
        try {
            idempotencyRepo.saveAndFlush(new OrderIdempotencyKeyEntity(
                shopId, operation, trimmed, orderId, actorUserId, targetOrderId, Instant.now(clock)
            ));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT", "Yêu cầu trùng lặp đang được xử lý, vui lòng thử lại.");
        }
    }

    private static String validateIdempotencyKey(String key) {
        String trimmed = key.trim();
        if (trimmed.length() > 80) {
            throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key tối đa 80 ký tự.");
        }
        return trimmed;
    }

    private static String validatePaymentMethod(String raw) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!"CASH".equals(normalized) && !"BANK_TRANSFER".equals(normalized)) {
            throw new BusinessRuleException("INVALID_PAYMENT_METHOD", "Phương thức thanh toán phải là CASH hoặc BANK_TRANSFER.");
        }
        return normalized;
    }

    private BigDecimal resolveDeliveryFee(CreateOrderCommand cmd, BigDecimal rentalAmount) {
        String pickupMethod = normalizePickupMethod(cmd.pickupMethod());
        if (!"LOCAL_DELIVERY".equals(pickupMethod)) {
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

    private BigDecimal calculateSuggestedLateFee(
        RentalOrderEntity order,
        List<RentalOrderItemEntity> items,
        int graceMinutes,
        Instant atTime
    ) {
        long minutesLate = Duration.between(order.getReturnDueAt(), atTime).toMinutes();
        if (minutesLate <= graceMinutes) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long billableMinutes = minutesLate - graceMinutes;
        long lateDays = Math.max(1L, (billableMinutes + 1439L) / 1440L);
        BigDecimal extraPerDayTotal = items.stream()
            .map(i -> i.getRentalExtraDayPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return extraPerDayTotal.multiply(BigDecimal.valueOf(lateDays)).setScale(2, RoundingMode.HALF_UP);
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
            .map(o -> buildResponse(
                o,
                customerById.get(o.getCustomerId()),
                itemsByOrder.getOrDefault(o.getId(), List.of()),
                shop,
                now,
                null,
                assignedByOrder.getOrDefault(o.getId(), Map.of())
            ))
            .toList();
    }

    private RentalOrderResponse toResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        return toResponse(order, customer, shop, null);
    }

    private RentalOrderResponse toResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop,
        String trackingToken
    ) {
        List<RentalOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return buildResponse(order, customer, items, shop, Instant.now(clock), trackingToken);
    }

    private RentalOrderResponse buildResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        List<RentalOrderItemEntity> items,
        ShopDirectory.ShopOperationalInfo shop,
        Instant now,
        String trackingToken
    ) {
        return buildResponse(order, customer, items, shop, now, trackingToken, null);
    }

    private RentalOrderResponse buildResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        List<RentalOrderItemEntity> items,
        ShopDirectory.ShopOperationalInfo shop,
        Instant now,
        String trackingToken,
        Map<UUID, List<RentalStockApi.AssignedUnitInfo>> assignedByItemOverride
    ) {
        int graceMinutes = shop != null ? shop.lateReturnGraceMinutes() : 60;
        BigDecimal suggestedLateFee = switch (order.getStatus()) {
            case IN_PROGRESS -> calculateSuggestedLateFee(order, items, graceMinutes, now);
            case COMPLETED -> order.getReturnedAt() != null
                ? calculateSuggestedLateFee(order, items, graceMinutes, order.getReturnedAt())
                : order.getLateFee();
            default -> BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        };

        CustomerSummaryResponse customerDto = customer != null
            ? toCustomerSummary(customer)
            : null;

        Map<UUID, List<RentalStockApi.AssignedUnitInfo>> assignedByItem = assignedByItemOverride != null
            ? assignedByItemOverride
            : rentalStockApi.findAssignedUnitsByOrder(order.getShopId(), order.getId());

        List<RentalOrderResponse.OrderItemResponse> itemDtos = items.stream()
            .map(i -> new RentalOrderResponse.OrderItemResponse(
                i.getId(),
                i.getVariantId(),
                i.getProductId(),
                i.getProductTitle(),
                i.getVariantSku(),
                i.getSizeLabel(),
                i.getColorLabel(),
                i.getQuantity(),
                i.getRentalBasePrice(),
                i.getRentalBaseDays(),
                i.getRentalExtraDayPrice(),
                i.getDepositPerUnit(),
                i.getLineRentalTotal(),
                i.getLineDepositTotal(),
                assignedByItem.getOrDefault(i.getId(), List.of()).stream()
                    .map(u -> new RentalOrderResponse.AssignedUnitDto(
                        u.unitId(),
                        u.unitCode(),
                        u.physicalCondition(),
                        u.returnCondition()
                    ))
                    .toList()
            ))
            .toList();

        return new RentalOrderResponse(
            order.getId(),
            order.getShopId(),
            shop != null ? shop.name() : null,
            shop != null ? shop.slug() : null,
            order.getPublicCode(),
            trackingToken,
            order.getStatus().name(),
            order.getHoldStage().name(),
            order.getChannel().name(),
            order.getHoldExpiresAt(),
            order.getTransferReportedAt(),
            order.getTransferProofRef(),
            order.getPickupAt(),
            order.getReturnDueAt(),
            order.getBlockEndAt(),
            order.getPickupMethod(),
            order.getReturnMethod(),
            order.getDeliveryAddress(),
            order.getDeliveryFee(),
            order.getAlterationNote(),
            deserializeChecklist(order.getAccessoriesChecklist()),
            order.getRentalAmount(),
            order.getAdvanceRequired(),
            order.getAdvancePaid(),
            order.getRentalPaid(),
            order.getDepositRequired(),
            order.getDepositCollected(),
            order.getLateFee(),
            suggestedLateFee,
            order.getDamageFee(),
            order.getDepositRefunded(),
            order.getExtraChargeCollected(),
            order.getSettlementNote(),
            order.getCreatedAt(),
            order.getConfirmedAt(),
            order.getHandedOverAt(),
            order.getReturnedAt(),
            order.getSettledAt(),
            order.getCancelledAt(),
            order.getCancelReason(),
            order.getBufferReleasedAt(),
            shop != null ? shop.bankAccountInfo() : "{}",
            customerDto,
            itemDtos
        );
    }

    private List<AccessoryCheckItem> parseProductAccessories(String rawJson, int orderQty) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            if (!root.isArray()) {
                return List.of();
            }
            List<AccessoryCheckItem> items = new ArrayList<>();
            for (JsonNode node : root) {
                if (node.isString()) {
                    String text = node.asString().trim();
                    if (!text.isEmpty()) {
                        items.add(new AccessoryCheckItem(text, orderQty, false, false));
                    }
                } else if (node.isObject()) {
                    String name = node.path("name").asString("").trim();
                    int qty = Math.max(1, node.path("qty").asInt(1));
                    if (!name.isEmpty()) {
                        items.add(new AccessoryCheckItem(name, qty * orderQty, false, false));
                    }
                }
            }
            return items;
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private String serializeChecklist(List<AccessoryCheckItem> items) {
        if (items == null || items.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(items);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<AccessoryCheckItem> deserializeChecklist(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<>() {});
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static String normalizePickupMethod(String raw) {
        if (raw != null && "LOCAL_DELIVERY".equalsIgnoreCase(raw.trim())) {
            return "LOCAL_DELIVERY";
        }
        return "IN_STORE";
    }

    private static String normalizeReturnMethod(String raw) {
        if (raw != null && "LOCAL_COLLECTION".equalsIgnoreCase(raw.trim())) {
            return "LOCAL_COLLECTION";
        }
        return "IN_STORE";
    }

    private static RentalOrderStatus parseStatus(String raw) {
        try {
            return RentalOrderStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_ORDER_STATUS", "Trạng thái đơn thuê không hợp lệ: " + raw);
        }
    }

    private static String formatVariantLabel(CatalogQueryApi.VariantCatalogInfo info) {
        List<String> parts = new ArrayList<>();
        if (info.sizeLabel() != null && !info.sizeLabel().isBlank()) parts.add("Size " + info.sizeLabel());
        if (info.colorLabel() != null && !info.colorLabel().isBlank()) parts.add(info.colorLabel());
        return parts.isEmpty() ? info.variantSku() : String.join(" - ", parts);
    }

    private static String generatePublicCode() {
        StringBuilder sb = new StringBuilder("DXR-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private static String effectiveKey(String idempotencyKey, UUID orderId, String operation) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            return operation + ":" + idempotencyKey.trim();
        }
        return "AUTO:" + orderId + ":" + operation;
    }
}
