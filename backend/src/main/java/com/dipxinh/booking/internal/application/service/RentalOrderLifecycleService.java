package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.domain.RentalHoldStage;
import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.domain.RentalPricingAndSettlementPolicy;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.booking.internal.web.dto.*;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.finance.api.RentalFinanceApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ExpiredHoldException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class RentalOrderLifecycleService {

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final RentalStockApi rentalStockApi;
    private final RentalFinanceApi rentalFinanceApi;
    private final ShopNotificationApi shopNotificationApi;
    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final RentalOrderSupport support;
    private final Clock clock;

    public RentalOrderLifecycleService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        RentalStockApi rentalStockApi,
        RentalFinanceApi rentalFinanceApi,
        ShopNotificationApi shopNotificationApi,
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        RentalOrderSupport support,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockApi = rentalStockApi;
        this.rentalFinanceApi = rentalFinanceApi;
        this.shopNotificationApi = shopNotificationApi;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.support = support;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse reportTransfer(UUID orderId, UUID userId, ReportTransferRequest request) {
        RentalOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn thuê này");
        }
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(order.getShopId());
        String proofRef = request != null && request.transferProofRef() != null ? request.transferProofRef().trim() : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse reportPublicTransfer(String shopSlug, String publicCode, PublicReportTransferRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        support.verifyPublicOrderAccess(order, customer, request != null ? request.customerPhone() : null, request != null ? request.trackingToken() : null);
        String proofRef = request != null && request.transferProofRef() != null ? request.transferProofRef().trim() : null;
        return reportTransferCore(order, customer, shop, proofRef);
    }

    @Transactional
    public RentalOrderResponse cancelPublicPendingOrder(String shopSlug, String publicCode, PublicCancelOrderRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        RentalOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê khớp với thông tin đã nhập"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        support.verifyPublicOrderAccess(order, customer, request != null ? request.customerPhone() : null, request != null ? request.trackingToken() : null);
        String reason = request != null && request.reason() != null && !request.reason().isBlank()
            ? request.reason().trim() : "Khách tự hủy đơn chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, reason);
    }

    @Transactional
    public RentalOrderResponse cancelMyPendingOrder(UUID orderId, UUID userId, String reason) {
        RentalOrderEntity order = orderRepo.findForUpdateById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        if (!Objects.equals(customer.getUserId(), userId)) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "Bạn không có quyền thao tác trên đơn thuê này");
        }
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(order.getShopId());
        String finalReason = reason != null && !reason.isBlank() ? reason.trim() : "Khách tự hủy đơn chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, finalReason);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public RentalOrderResponse confirmAdvance(
        UUID shopId, UUID orderId, UUID actorUserId, ConfirmAdvanceRequest request, String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shopId, "CONFIRM_ADVANCE", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);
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
        if (order.getHoldStage() == RentalHoldStage.AWAITING_VERIFICATION
            && order.getVerificationExpiresAt() != null
            && !now.isBefore(order.getVerificationExpiresAt())) {
            order.expire(now);
            orderRepo.save(order);
            throw new ExpiredHoldException("Đơn chờ duyệt chứng từ đã quá hạn giữ chỗ");
        }

        BigDecimal advanceAmount = order.getAdvanceRequired();
        order.confirmAdvance(advanceAmount, now);
        RentalOrderEntity saved = orderRepo.save(order);

        String method = request != null && request.paymentMethod() != null
            ? RentalOrderSupport.validatePaymentMethod(request.paymentMethod()) : "BANK_TRANSFER";
        String extRef = request != null && request.externalReference() != null
            ? request.externalReference() : order.getTransferProofRef();
        String txKey = RentalOrderSupport.effectiveKey(idempotencyKey, orderId, "CONFIRM_ADVANCE");

        rentalFinanceApi.recordAdvancePayment(shopId, orderId, advanceAmount, method, extRef, actorUserId, txKey);
        support.recordIdempotencyKey(shopId, "CONFIRM_ADVANCE", idempotencyKey, orderId, actorUserId, orderId);
        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        support.enqueueCustomerEmail(
            shopId, "RENTAL_ADVANCE_CONFIRMED", saved.getId(), customer,
            "[" + shop.name() + "] Đã xác nhận cọc đơn thuê #" + saved.getPublicCode(),
            "Cửa hàng " + shop.name() + " đã xác nhận nhận cọc " + advanceAmount.toPlainString()
                + " đ cho đơn thuê #" + saved.getPublicCode() + ". Đơn của bạn đã chuyển sang trạng thái ĐÃ XÁC NHẬN."
        );
        return support.toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse handoverOrder(
        UUID shopId, UUID orderId, UUID actorUserId, HandoverOrderRequest request, String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shopId, "HANDOVER", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể giao đồ cho đơn đã xác nhận cọc");
        }

        BigDecimal totalRentalDue = order.getRentalAmount().add(order.getDeliveryFee());
        BigDecimal remainingRental = totalRentalDue.subtract(order.getAdvancePaid()).max(BigDecimal.ZERO);
        BigDecimal depositCollected = request != null && request.depositCollected() != null
            ? request.depositCollected().setScale(2, RoundingMode.HALF_UP) : order.getDepositRequired();

        if (depositCollected.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_DEPOSIT", "Tiền cọc thế chân không được âm");
        }
        if (depositCollected.compareTo(order.getDepositRequired()) < 0) {
            throw new BusinessRuleException("INSUFFICIENT_DEPOSIT",
                "Phải thu đủ 100% tiền cọc thế chân (" + order.getDepositRequired().toPlainString() + " đ) trước khi giao đồ");
        }

        String checklistJson = request != null && request.accessoriesChecklist() != null
            ? support.serializeChecklist(request.accessoriesChecklist()) : null;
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
                return new RentalStockApi.ItemUnitAssignmentCommand(item.getId(), item.getVariantId(), item.getQuantity(), selectedUnitIds);
            })
            .toList();
        rentalStockApi.assignUnitsForHandover(shopId, orderId, actorUserId, unitCommands);

        order.handover(totalRentalDue, depositCollected, checklistJson, actorUserId, now);
        RentalOrderEntity saved = orderRepo.save(order);

        String method = request != null && request.paymentMethod() != null
            ? RentalOrderSupport.validatePaymentMethod(request.paymentMethod()) : "CASH";
        String txKey = RentalOrderSupport.effectiveKey(idempotencyKey, orderId, "HANDOVER");

        rentalFinanceApi.recordHandoverCollection(shopId, orderId, remainingRental, depositCollected, method, actorUserId, txKey);
        support.recordIdempotencyKey(shopId, "HANDOVER", idempotencyKey, orderId, actorUserId, orderId);
        return support.toResponse(saved, support.loadCustomer(saved.getCustomerId()), shop);
    }

    @Transactional
    public RentalOrderResponse returnAndSettleOrder(
        UUID shopId, UUID orderId, UUID actorUserId, ReturnAndSettleRequest request, String idempotencyKey
    ) {
        ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shopId, "RETURN_SETTLE", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.IN_PROGRESS) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể nhận trả và tất toán đơn đang thuê (IN_PROGRESS)");
        }

        List<RentalOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(shopId, orderId);
        Instant now = Instant.now(clock);

        BigDecimal suggestedLateFee = support.calculateSuggestedLateFee(order, items, shop.lateReturnGraceMinutes(), now);
        BigDecimal lateFee = request != null && request.lateFee() != null
            ? request.lateFee().setScale(2, RoundingMode.HALF_UP) : suggestedLateFee;
        BigDecimal damageFee = request != null && request.damageFee() != null
            ? request.damageFee().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (lateFee.compareTo(BigDecimal.ZERO) < 0 || damageFee.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_FEE", "Phí trễ hạn và phí hư hỏng không được âm");
        }
        if (lateFee.compareTo(suggestedLateFee) < 0) {
            if (!actorRole.hasAtLeast(ShopRoleCode.MANAGER)) {
                throw new ForbiddenException("MANAGER_REQUIRED", "Chỉ Quản lý hoặc Chủ cửa hàng mới được miễn hoặc giảm phí trả trễ");
            }
            support.recordAuditLog(
                shopId, actorUserId, "RENTAL_WAIVE_LATE_FEE", "RENTAL_ORDER", orderId,
                Map.of("suggestedLateFee", suggestedLateFee.toPlainString()),
                Map.of("lateFee", lateFee.toPlainString())
            );
        }

        BigDecimal paidNow = request != null ? request.extraChargePaidNow() : null;
        RentalPricingAndSettlementPolicy.SettlementResult settlement;
        try {
            settlement = RentalPricingAndSettlementPolicy.calculateSettlement(
                order.getDepositCollected(), lateFee, damageFee, paidNow
            );
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_EXTRA_CHARGE_PAYMENT", ex.getMessage());
        }
        String checklistJson = request != null && request.accessoriesChecklist() != null
            ? support.serializeChecklist(request.accessoriesChecklist()) : null;
        String note = request != null ? request.settlementNote() : null;
        Instant newBlockEndAt = now.plus(shop.postReturnBufferHours(), ChronoUnit.HOURS);

        order.returnAndSettle(
            lateFee, damageFee, settlement.depositRefunded(), settlement.extraChargeCollected(),
            settlement.extraChargeDue(), note, checklistJson, actorUserId, now, newBlockEndAt
        );
        RentalOrderEntity saved = orderRepo.save(order);

        List<RentalStockApi.UnitReturnOutcome> unitOutcomes = request != null && request.unitOutcomes() != null
            ? request.unitOutcomes().stream()
                .map(o -> new RentalStockApi.UnitReturnOutcome(o.rentalUnitId(), o.returnCondition(), o.notes()))
                .toList()
            : List.of();
        boolean anyCleaning = rentalStockApi.releaseUnitsOnReturn(shopId, orderId, newBlockEndAt, unitOutcomes);
        if (saved.getStatus() == RentalOrderStatus.COMPLETED && (!anyCleaning || shop.postReturnBufferHours() <= 0)) {
            saved.releaseBufferEarly(now);
            saved = orderRepo.save(saved);
        }

        String method = request != null ? request.refundMethod() : "CASH";
        String extraChargeMethod = request != null && request.extraChargeMethod() != null && !request.extraChargeMethod().isBlank()
            ? request.extraChargeMethod() : "CASH";
        String txKey = RentalOrderSupport.effectiveKey(idempotencyKey, orderId, "RETURN_SETTLE");
        boolean closeDepositAccount = settlement.extraChargeDue().compareTo(BigDecimal.ZERO) == 0;

        rentalFinanceApi.recordReturnSettlement(
            shopId, orderId, lateFee, damageFee, settlement.depositRefunded(),
            settlement.extraChargeCollected(), method, extraChargeMethod, actorUserId, txKey, closeDepositAccount
        );
        support.recordIdempotencyKey(shopId, "RETURN_SETTLE", idempotencyKey, orderId, actorUserId, orderId);
        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        String debtNotice = settlement.extraChargeDue().compareTo(BigDecimal.ZERO) > 0
            ? ", Còn nợ: " + settlement.extraChargeDue().toPlainString() + " đ."
            : ".";
        support.enqueueCustomerEmail(
            shopId, "RENTAL_SETTLED", saved.getId(), customer,
            "[" + shop.name() + "] Biên nhận trả đồ & tất toán đơn #" + saved.getPublicCode(),
            "Đơn thuê #" + saved.getPublicCode() + " đã nhận trả đồ. Phí trễ: " + lateFee.toPlainString()
                + " đ, Phí hỏng: " + damageFee.toPlainString() + " đ, Hoàn cọc: " + settlement.depositRefunded().toPlainString()
                + " đ, Đóng bù thêm: " + settlement.extraChargeCollected().toPlainString() + " đ" + debtNotice
        );
        return support.toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse collectDebt(
        UUID shopId, UUID orderId, UUID actorUserId, CollectDebtRequest request, String idempotencyKey
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<RentalOrderResponse> replay = support.findIdempotentOrder(shopId, "COLLECT_DEBT", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }

        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);
        if (order.getStatus() != RentalOrderStatus.SETTLEMENT_PENDING) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn thuê không có công nợ đang chờ thu (SETTLEMENT_PENDING).");
        }
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(order.getExtraChargeDue()) > 0) {
            throw new BusinessRuleException(
                "INVALID_DEBT_AMOUNT",
                "Số tiền thu phải lớn hơn 0 và không vượt quá công nợ còn lại (" + order.getExtraChargeDue().toPlainString() + " đ)."
            );
        }

        Instant now = Instant.now(clock);
        order.collectDebt(amount, request.note(), actorUserId, now);
        RentalOrderEntity saved = orderRepo.save(order);

        String method = request.paymentMethod() != null && !request.paymentMethod().isBlank()
            ? RentalOrderSupport.validatePaymentMethod(request.paymentMethod()) : "CASH";
        boolean fullyPaid = saved.getExtraChargeDue().compareTo(BigDecimal.ZERO) == 0;
        String txKey = RentalOrderSupport.effectiveKey(idempotencyKey, orderId, "DEBT_" + now.toEpochMilli());
        rentalFinanceApi.recordDebtCollection(shopId, orderId, amount, method, actorUserId, txKey, fullyPaid);
        support.recordIdempotencyKey(shopId, "COLLECT_DEBT", idempotencyKey, orderId, actorUserId, orderId);

        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        support.enqueueCustomerEmail(
            shopId, "RENTAL_DEBT_COLLECTED", saved.getId(), customer,
            "[" + shop.name() + "] Xác nhận thu công nợ đơn thuê #" + saved.getPublicCode(),
            "Cửa hàng đã nhận " + amount.toPlainString() + " đ tiền bồi thường cho đơn #" + saved.getPublicCode()
                + (fullyPaid ? ". Đơn thuê đã tất toán hoàn tất!" : ". Công nợ còn lại: " + saved.getExtraChargeDue().toPlainString() + " đ.")
        );
        return support.toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse swapVariant(
        UUID shopId, UUID orderId, UUID actorUserId, SwapRentalVariantRequest request
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ được đổi size/màu cho đơn thuê đã xác nhận cọc (CONFIRMED).");
        }

        RentalOrderItemEntity item = itemRepo.findAllByShopIdAndOrderId(shopId, orderId).stream()
            .filter(i -> i.getId().equals(request.orderItemId()))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_ITEM_NOT_FOUND", "Không tìm thấy dòng sản phẩm trong đơn thuê."));

        UUID oldVariantId = item.getVariantId();
        UUID newVariantId = request.newVariantId();
        if (oldVariantId.equals(newVariantId)) {
            throw new BusinessRuleException("SAME_VARIANT", "Biến thể mới trùng với biến thể hiện tại.");
        }

        CatalogQueryApi.VariantCatalogInfo oldVariant = catalogQueryApi.findVariant(shopId, oldVariantId)
            .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể hiện tại."));
        CatalogQueryApi.VariantCatalogInfo newVariant = catalogQueryApi.findVariant(shopId, newVariantId)
            .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể mới."));

        if (!Objects.equals(oldVariant.productId(), newVariant.productId())) {
            throw new BusinessRuleException("PRICE_MISMATCH_MANAGER_CANCEL_REQUIRED",
                "Chỉ được đổi biến thể cùng mẫu sản phẩm. Để đổi sang mẫu khác, vui lòng nhờ Quản lý hủy đơn cũ và tạo đơn mới.");
        }
        if (compareMoney(oldVariant.rentalBasePrice(), newVariant.rentalBasePrice()) != 0
            || oldVariant.rentalBaseDays() != newVariant.rentalBaseDays()
            || compareMoney(oldVariant.rentalExtraDayPrice(), newVariant.rentalExtraDayPrice()) != 0
            || compareMoney(oldVariant.securityDepositAmount(), newVariant.securityDepositAmount()) != 0) {
            throw new BusinessRuleException("PRICE_MISMATCH_MANAGER_CANCEL_REQUIRED",
                "Biến thể mới khác giá thuê hoặc tiền cọc. Vui lòng nhờ Quản lý hủy đơn cũ và tạo đơn mới.");
        }

        // Deterministic dual-variant lock to prevent deadlocks
        List<UUID> sortedIds = new ArrayList<>(List.of(oldVariantId, newVariantId));
        sortedIds.sort(UUID::compareTo);
        int usableNew = 0;
        for (UUID vid : sortedIds) {
            int usable = rentalStockApi.lockAndGetUsableQuantity(shopId, vid);
            if (vid.equals(newVariantId)) {
                usableNew = usable;
            }
        }

        Instant blockEnd = order.getBlockEndAt() != null
            ? order.getBlockEndAt()
            : order.getReturnDueAt().plus(Math.max(0, shop.postReturnBufferHours()), ChronoUnit.HOURS);
        int peakBooked = rentalStockApi.computePeakBookedQuantity(
            shopId, newVariantId, order.getPickupAt(), blockEnd, Math.max(0, shop.postReturnBufferHours())
        );
        if (usableNew - peakBooked < item.getQuantity()) {
            throw new ConflictException(
                "INSUFFICIENT_RENTAL_STOCK",
                "Biến thể mới (" + (newVariant.sizeLabel() != null ? newVariant.sizeLabel() : newVariant.variantSku())
                    + ") không đủ tồn kho trống trong khoảng thời gian đã đặt."
            );
        }

        item.swapVariant(newVariantId, newVariant.variantSku(), newVariant.sizeLabel(), newVariant.colorLabel());
        itemRepo.save(item);

        support.recordAuditLog(
            shopId, actorUserId, "RENTAL_SWAP_VARIANT", "RENTAL_ORDER", orderId,
            Map.of("variantId", oldVariantId.toString(), "sku", String.valueOf(oldVariant.variantSku()), "size", String.valueOf(oldVariant.sizeLabel())),
            Map.of("variantId", newVariantId.toString(), "sku", String.valueOf(newVariant.variantSku()), "size", String.valueOf(newVariant.sizeLabel()),
                "reason", request.reason() != null ? request.reason().trim() : "")
        );

        CustomerProfileEntity customer = support.loadCustomer(order.getCustomerId());
        support.enqueueCustomerEmail(
            shopId, "RENTAL_VARIANT_SWAPPED", order.getId(), customer,
            "[" + shop.name() + "] Đã đổi size/màu cho đơn thuê #" + order.getPublicCode(),
            "Cửa hàng đã cập nhật sản phẩm " + item.getProductTitle()
                + " sang biến thể " + (newVariant.sizeLabel() != null ? "Size " + newVariant.sizeLabel() : newVariant.variantSku())
                + (newVariant.colorLabel() != null ? " - " + newVariant.colorLabel() : "") + "."
        );
        return support.toResponse(order, customer, shop);
    }

    private static int compareMoney(BigDecimal a, BigDecimal b) {
        BigDecimal left = a != null ? a : BigDecimal.ZERO;
        BigDecimal right = b != null ? b : BigDecimal.ZERO;
        return left.compareTo(right);
    }

    @Transactional
    public RentalOrderResponse releaseBufferEarly(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.COMPLETED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể mở kho sớm cho đơn đã hoàn tất trả đồ");
        }
        if (order.getBufferReleasedAt() != null) {
            return support.toResponse(order, support.loadCustomer(order.getCustomerId()), shop);
        }
        Instant now = Instant.now(clock);
        if (order.getBlockEndAt() != null && order.getBlockEndAt().isAfter(now)) {
            order.releaseBufferEarly(now);
            order = orderRepo.save(order);
        }
        rentalStockApi.releaseOrderUnitsFromCleaning(shopId, orderId);
        return support.toResponse(order, support.loadCustomer(order.getCustomerId()), shop);
    }

    @Transactional
    public RentalOrderResponse cancelOrder(UUID shopId, UUID orderId, UUID actorUserId, CancelOrderRequest request) {
        ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);

        if (order.getStatus() == RentalOrderStatus.CANCELLED || order.getStatus() == RentalOrderStatus.EXPIRED) {
            return support.toResponse(order, support.loadCustomer(order.getCustomerId()), shop);
        }
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT && order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Không thể hủy đơn đã giao đồ hoặc đã hoàn tất");
        }
        if (order.getStatus() == RentalOrderStatus.CONFIRMED && !actorRole.hasAtLeast(ShopRoleCode.MANAGER)) {
            throw new ForbiddenException("MANAGER_REQUIRED", "Chỉ Quản lý hoặc Chủ cửa hàng mới được hủy đơn thuê đã xác nhận cọc");
        }

        Instant now = Instant.now(clock);
        boolean eligibleForFreeCancel = RentalPricingAndSettlementPolicy.isFreeCancellationEligible(order.getPickupAt(), now);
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
                shopId, orderId, order.getAdvancePaid(), refundMethod, actorUserId,
                RentalOrderSupport.effectiveKey(null, orderId, "CANCEL_REFUND")
            );
        }

        String reason = request != null && request.reason() != null ? request.reason().trim() : null;
        order.cancel(reason, now);
        RentalOrderEntity saved = orderRepo.save(order);
        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        String refundNotice = shouldRefund
            ? " Tiền cọc " + saved.getAdvancePaid().toPlainString() + " đ đã được ghi nhận hoàn lại."
            : (saved.getAdvancePaid().compareTo(BigDecimal.ZERO) > 0
                ? " Tiền cọc giữ lịch không được hoàn theo quy định hủy đơn." : "");
        support.enqueueCustomerEmail(
            shopId, "RENTAL_CANCELLED", saved.getId(), customer,
            "[" + shop.name() + "] Hủy đơn thuê #" + saved.getPublicCode(),
            "Đơn thuê #" + saved.getPublicCode() + " đã bị hủy."
                + (reason != null && !reason.isBlank() ? " Lý do: " + reason + "." : "") + refundNotice
        );
        return support.toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse markNoShow(UUID shopId, UUID orderId, UUID actorUserId, String reason) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể đánh dấu No-Show cho đơn thuê đã xác nhận cọc (CONFIRMED).");
        }
        Instant now = Instant.now(clock);
        if (order.getPickupAt() != null && now.isBefore(order.getPickupAt())) {
            throw new BusinessRuleException("PICKUP_TIME_NOT_REACHED", "Chưa đến giờ nhận đồ dự kiến, không thể đánh dấu No-Show.");
        }

        String finalReason = reason != null && !reason.isBlank()
            ? reason.trim()
            : "Khách không đến nhận đồ (No-Show) - giữ lại tiền cọc giữ lịch";
        order.cancel(finalReason, now);
        RentalOrderEntity saved = orderRepo.save(order);

        support.recordAuditLog(
            shopId, actorUserId, "RENTAL_MARK_NO_SHOW", "RENTAL_ORDER", orderId,
            Map.of("status", "CONFIRMED"),
            Map.of("status", "CANCELLED", "reason", finalReason, "advanceForfeited", saved.getAdvancePaid().toPlainString())
        );

        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        support.enqueueCustomerEmail(
            shopId, "RENTAL_MARK_NO_SHOW", saved.getId(), customer,
            "[" + shop.name() + "] Hủy đơn thuê #" + saved.getPublicCode() + " do không đến nhận đồ",
            "Đơn thuê #" + saved.getPublicCode() + " đã được đánh dấu không đến nhận (No-Show) và giải phóng lịch thuê. "
                + (saved.getAdvancePaid().compareTo(BigDecimal.ZERO) > 0
                    ? "Tiền cọc giữ lịch " + saved.getAdvancePaid().toPlainString() + " đ không được hoàn theo quy định."
                    : "")
        );
        return support.toResponse(saved, customer, shop);
    }

    @Transactional
    public RentalOrderResponse rejectTransfer(UUID shopId, UUID orderId, UUID actorUserId, String reason) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        RentalOrderEntity order = support.lockOrderForShop(shopId, orderId);

        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể từ chối chứng từ khi đơn đang chờ thanh toán cọc.");
        }

        String finalReason = reason != null && !reason.isBlank()
            ? reason.trim() : "Chứng từ chuyển khoản chưa hợp lệ hoặc chưa nhận được tiền";
        Instant now = Instant.now(clock);
        order.cancel(finalReason, now);
        RentalOrderEntity saved = orderRepo.save(order);

        support.recordAuditLog(
            shopId, actorUserId, "RENTAL_REJECT_TRANSFER", "RENTAL_ORDER", orderId,
            Map.of("status", "PENDING_PAYMENT"),
            Map.of("status", "CANCELLED", "reason", finalReason)
        );

        CustomerProfileEntity customer = support.loadCustomer(saved.getCustomerId());
        support.enqueueCustomerEmail(
            shopId, "RENTAL_TRANSFER_REJECTED", saved.getId(), customer,
            "[" + shop.name() + "] Chứng từ chuyển khoản đơn #" + saved.getPublicCode() + " chưa được xác nhận",
            "Đơn thuê #" + saved.getPublicCode() + " đã bị hủy do chứng từ chuyển khoản chưa hợp lệ. Lý do: " + finalReason + "."
        );
        return support.toResponse(saved, customer, shop);
    }

    private RentalOrderResponse reportTransferCore(
        RentalOrderEntity order, CustomerProfileEntity customer, ShopDirectory.ShopOperationalInfo shop, String proofRef
    ) {
        Instant now = Instant.now(clock);
        if (order.getStatus() == RentalOrderStatus.PENDING_PAYMENT && order.getHoldStage() == RentalHoldStage.AWAITING_VERIFICATION) {
            return support.toResponse(order, customer, shop);
        }
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT || order.getHoldStage() != RentalHoldStage.AWAITING_TRANSFER) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn thuê không ở trạng thái chờ báo chuyển khoản");
        }
        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            order.expire(now);
            orderRepo.save(order);
            throw new ExpiredHoldException("Thời gian giữ chỗ 15 phút đã hết hạn, vui lòng đặt lại đơn mới");
        }

        Instant verificationExpiresAt = now.plus(Math.max(1, shop.verificationHoldHours()), ChronoUnit.HOURS);
        if (order.getPickupAt() != null && order.getPickupAt().isBefore(verificationExpiresAt)) {
            verificationExpiresAt = order.getPickupAt();
        }
        if (!verificationExpiresAt.isAfter(now)) {
            order.expire(now);
            orderRepo.save(order);
            throw new ExpiredHoldException("Đã quá giờ nhận đồ, không thể báo chuyển khoản cho đơn này");
        }

        order.reportTransfer(proofRef, now, verificationExpiresAt);
        RentalOrderEntity saved = orderRepo.save(order);
        shopNotificationApi.notifyShopStaff(
            shop.id(), "RENTAL_TRANSFER_REPORTED", saved.getId(),
            Map.of(
                "title", "Báo chuyển khoản đơn thuê #" + saved.getPublicCode(),
                "message", customer.getContactName() + " đã báo chuyển khoản cọc giữ chỗ" + (proofRef != null ? " (" + proofRef + ")" : "") + ".",
                "orderId", saved.getId().toString(),
                "publicCode", saved.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders"
            )
        );
        return support.toResponse(saved, customer, shop);
    }

    private RentalOrderResponse cancelPendingOrderCore(
        RentalOrderEntity order, CustomerProfileEntity customer, ShopDirectory.ShopOperationalInfo shop, String reason
    ) {
        if (order.getStatus() != RentalOrderStatus.PENDING_PAYMENT) {
            throw new ConflictException("INVALID_ORDER_STATE", "Chỉ có thể tự hủy đơn khi đang ở trạng thái chờ thanh toán cọc.");
        }
        order.cancel(reason, Instant.now(clock));
        return support.toResponse(orderRepo.save(order), customer, shop);
    }
}
