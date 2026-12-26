package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.*;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ExpiredHoldException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SaleOrderLifecycleService {

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final SaleStockApi saleStockApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final ShopNotificationApi shopNotificationApi;
    private final SaleHoldExpirationService holdExpirationService;
    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SaleOrderSupport support;
    private final Clock clock;

    public SaleOrderLifecycleService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        SaleStockApi saleStockApi,
        CustomerDirectoryApi customerDirectoryApi,
        ShopNotificationApi shopNotificationApi,
        SaleHoldExpirationService holdExpirationService,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SaleOrderSupport support,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.saleStockApi = saleStockApi;
        this.customerDirectoryApi = customerDirectoryApi;
        this.shopNotificationApi = shopNotificationApi;
        this.holdExpirationService = holdExpirationService;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.support = support;
        this.clock = clock;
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
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(order.getShopId());
        return reportTransferCore(order, customer, shop, request != null ? SaleOrderSupport.trimOrNull(request.transferProofRef()) : null);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse reportPublicTransfer(String slug, String publicCode, PublicSaleReportTransferRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        support.verifyPublicOrderAccess(order, customer, request != null ? request.customerPhone() : null, request != null ? request.trackingToken() : null);
        return reportTransferCore(order, customer, shop, request != null ? SaleOrderSupport.trimOrNull(request.transferProofRef()) : null);
    }

    @Transactional
    public SaleOrderResponse cancelPublicPendingOrder(String slug, String publicCode, PublicSaleCancelRequest request) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndPublicCodeIgnoreCase(shop.id(), publicCode.trim())
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập"));
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId())
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        support.verifyPublicOrderAccess(order, customer, request != null ? request.customerPhone() : null, request != null ? request.trackingToken() : null);
        String reason = request != null && SaleOrderSupport.trimOrNull(request.reason()) != null
            ? SaleOrderSupport.trimOrNull(request.reason()) : "Khách tự hủy đơn mua chờ thanh toán";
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
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(order.getShopId());
        String finalReason = SaleOrderSupport.trimOrNull(reason) != null ? SaleOrderSupport.trimOrNull(reason) : "Khách tự hủy đơn mua chờ thanh toán";
        return cancelPendingOrderCore(order, customer, shop, finalReason);
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse confirmPayment(
        UUID shopId, UUID orderId, UUID actorUserId, ConfirmSalePaymentRequest request, String idempotencyKey
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);

        Optional<SaleOrderResponse> replay = support.findIdempotentOrder(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, actorUserId, orderId, shop);
        if (replay.isPresent()) {
            return replay.get();
        }
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.PAID || order.getStatus() == SaleOrderStatus.COMPLETED) {
            return support.loadSingleResponse(order, shop);
        }
        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể xác nhận tiền cho đơn đang chờ thanh toán");
        }

        Instant now = Instant.now(clock);
        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireLockedOrderInCurrentTx(order, now);
            throw new ExpiredHoldException(
                order.getTransferReportedAt() != null
                    ? "Đơn mua chờ duyệt chứng từ đã quá hạn giữ hàng"
                    : "Đơn mua đã quá hạn giữ hàng"
            );
        }

        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(shopId, orderId).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();
        for (SaleOrderItemEntity item : items) {
            saleStockApi.commitSaleOut(shopId, item.getVariantId(), item.getQuantity(), true, order.getPublicCode(), actorUserId);
        }

        String method = request != null && request.paymentMethod() != null
            ? SaleOrderSupport.normalizePaymentMethod(request.paymentMethod(), order.getPaymentMethod())
            : order.getPaymentMethod();
        String proofRef = request != null ? SaleOrderSupport.trimOrNull(request.transferProofRef()) : null;

        order.markPaid(method, proofRef, actorUserId, now);
        SaleOrderEntity saved = orderRepo.save(order);
        support.recordIdempotencyKey(shopId, "CONFIRM_SALE_PAYMENT", idempotencyKey, orderId, actorUserId, orderId, now);

        SaleOrderResponse response = support.loadSingleResponse(saved, shop);
        if (response.customer() != null) {
            support.enqueueCustomerEmail(
                shopId, "SALE_PAYMENT_CONFIRMED", saved.getId(), response.customer().email(), response.customer().name(),
                "[" + shop.name() + "] Đã xác nhận thanh toán đơn mua #" + saved.getPublicCode(),
                "Đơn mua #" + saved.getPublicCode() + " đã được xác nhận thanh toán (" + saved.getTotalAmount().toPlainString() + " đ)."
            );
        }
        return response;
    }

    @Transactional(noRollbackFor = ExpiredHoldException.class)
    public SaleOrderResponse confirmCodOrder(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (!"COD".equalsIgnoreCase(order.getPaymentMethod())) {
            throw new BusinessRuleException("NOT_COD_ORDER", "Chỉ áp dụng xác nhận COD cho đơn thanh toán khi nhận hàng (COD).");
        }
        if (order.getCodConfirmedAt() != null) {
            return support.loadSingleResponse(order, shop);
        }
        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể xác nhận COD cho đơn đang chờ xác nhận.");
        }

        Instant now = Instant.now(clock);
        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireLockedOrderInCurrentTx(order, now);
            throw new ExpiredHoldException("Đơn COD đã quá hạn xác nhận và đã tự động trả kho.");
        }

        order.confirmCod(actorUserId, now);
        SaleOrderEntity saved = orderRepo.save(order);
        SaleOrderResponse response = support.loadSingleResponse(saved, shop);
        if (response.customer() != null) {
            support.enqueueCustomerEmail(
                shopId, "SALE_COD_CONFIRMED", saved.getId(), response.customer().email(), response.customer().name(),
                "[" + shop.name() + "] Đã xác nhận đơn mua COD #" + saved.getPublicCode(),
                "Cửa hàng " + shop.name() + " đã xác nhận đơn COD #" + saved.getPublicCode()
                    + " và đang chuẩn bị giao hàng. Tổng thanh toán khi nhận hàng: " + saved.getTotalAmount().toPlainString() + " đ."
            );
        }
        return response;
    }

    @Transactional
    public SaleOrderResponse completeOrder(UUID shopId, UUID orderId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.COMPLETED) {
            return support.loadSingleResponse(order, shop);
        }
        if (order.getStatus() != SaleOrderStatus.PAID) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ có thể hoàn tất giao hàng cho đơn đã thanh toán (PAID)");
        }

        order.markCompleted(actorUserId, Instant.now(clock));
        SaleOrderEntity saved = orderRepo.save(order);
        SaleOrderResponse response = support.loadSingleResponse(saved, shop);
        if (response.customer() != null) {
            support.enqueueCustomerEmail(
                shopId, "SALE_COMPLETED", saved.getId(), response.customer().email(), response.customer().name(),
                "[" + shop.name() + "] Giao hàng hoàn tất đơn mua #" + saved.getPublicCode(),
                "Đơn mua #" + saved.getPublicCode() + " đã được giao thành công. Cảm ơn bạn đã mua sắm tại " + shop.name() + "."
            );
        }
        return response;
    }

    @Transactional
    public SaleOrderResponse cancelOrder(UUID shopId, UUID orderId, UUID actorUserId, CancelSaleOrderRequest request) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() == SaleOrderStatus.CANCELLED || order.getStatus() == SaleOrderStatus.EXPIRED) {
            return support.loadSingleResponse(order, shop);
        }

        String reason = request != null && SaleOrderSupport.trimOrNull(request.reason()) != null
            ? SaleOrderSupport.trimOrNull(request.reason()) : "Hủy đơn bán hàng";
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
            ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
            boolean overrideWindow = request != null && Boolean.TRUE.equals(request.overrideReturnWindow());
            enforceReturnWindow(order, shop.saleReturnWindowDays(), now, overrideWindow, actorRole);
            boolean restock = request == null || !Boolean.FALSE.equals(request.restock());
            String refundMethod = resolveRefundMethod(request != null ? request.refundMethod() : null, order.getPaymentMethod());
            for (SaleOrderItemEntity item : items) {
                int remainingQty = item.getQuantity() - item.getRefundedQuantity();
                if (remainingQty > 0) {
                    if (restock) {
                        saleStockApi.restockCancelledSale(shopId, item.getVariantId(), remainingQty, order.getPublicCode(), reason, actorUserId);
                    }
                    item.addRefundedQuantity(remainingQty);
                    itemRepo.save(item);
                }
            }
            BigDecimal remainingRefundable = order.getPaidAmount()
                .subtract(order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO)
                .max(BigDecimal.ZERO);
            order.addPartialRefund(remainingRefundable, refundMethod, reason, now, true);
        } else {
            order.markCancelled(reason, now);
        }

        SaleOrderEntity saved = orderRepo.save(order);
        SaleOrderResponse response = support.loadSingleResponse(saved, shop);
        if (response.customer() != null) {
            String refundNote = saved.getRefundedAmount() != null && saved.getRefundedAmount().compareTo(BigDecimal.ZERO) > 0
                ? " Số tiền hoàn lại: " + saved.getRefundedAmount().toPlainString() + " đ (" + saved.getRefundMethod() + ")." : "";
            support.enqueueCustomerEmail(
                shopId, "SALE_CANCELLED", saved.getId(), response.customer().email(), response.customer().name(),
                "[" + shop.name() + "] Hủy đơn mua #" + saved.getPublicCode(),
                "Đơn mua #" + saved.getPublicCode() + " đã bị hủy. Lý do: " + reason + "." + refundNote
            );
        }
        return response;
    }

    @Transactional
    public SaleOrderResponse refundItems(UUID shopId, UUID orderId, UUID actorUserId, PartialSaleRefundRequest request) {
        ShopRoleCode actorRole = tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        ShopDirectory.ShopOperationalInfo shop = support.loadShopOperationalInfo(shopId);
        SaleOrderEntity order = orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng"));

        if (order.getStatus() != SaleOrderStatus.PAID && order.getStatus() != SaleOrderStatus.COMPLETED) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Chỉ hỗ trợ hoàn trả một phần cho đơn đã thanh toán hoặc đã giao.");
        }

        Instant now = Instant.now(clock);
        boolean overrideWindow = Boolean.TRUE.equals(request.overrideReturnWindow());
        enforceReturnWindow(order, shop.saleReturnWindowDays(), now, overrideWindow, actorRole);

        String reason = SaleOrderSupport.trimOrNull(request.reason()) != null
            ? SaleOrderSupport.trimOrNull(request.reason()) : "Hoàn trả một phần đơn bán";
        String refundMethod = resolveRefundMethod(request.refundMethod(), order.getPaymentMethod());

        List<SaleOrderItemEntity> allItems = itemRepo.findAllByShopIdAndOrderId(shopId, orderId);
        Map<UUID, SaleOrderItemEntity> byId = new LinkedHashMap<>();
        for (SaleOrderItemEntity item : allItems) {
            byId.put(item.getId(), item);
        }

        BigDecimal refundDelta = BigDecimal.ZERO;
        List<PartialSaleRefundRequest.RefundLine> sortedLines = request.items().stream()
            .sorted(Comparator.comparing(l -> {
                SaleOrderItemEntity target = byId.get(l.orderItemId());
                return target != null ? target.getVariantId() : l.orderItemId();
            }))
            .toList();

        for (PartialSaleRefundRequest.RefundLine line : sortedLines) {
            SaleOrderItemEntity item = byId.get(line.orderItemId());
            if (item == null) {
                throw new ResourceNotFoundException("SALE_ORDER_ITEM_NOT_FOUND", "Không tìm thấy dòng sản phẩm trong đơn bán.");
            }
            int remaining = item.getQuantity() - item.getRefundedQuantity();
            if (line.quantity() <= 0 || line.quantity() > remaining) {
                throw new BusinessRuleException(
                    "INVALID_REFUND_QUANTITY",
                    "Số lượng hoàn cho sản phẩm " + item.getProductTitle() + " vượt quá số lượng còn lại (" + remaining + ")."
                );
            }
            boolean restock = !Boolean.FALSE.equals(line.restock());
            if (restock) {
                saleStockApi.restockCancelledSale(shopId, item.getVariantId(), line.quantity(), order.getPublicCode(), reason, actorUserId);
            }
            item.addRefundedQuantity(line.quantity());
            itemRepo.save(item);
            refundDelta = refundDelta.add(item.getUnitSalePrice().multiply(BigDecimal.valueOf(line.quantity())));
        }

        boolean allItemsRefunded = allItems.stream().allMatch(i -> i.getRefundedQuantity() >= i.getQuantity());
        if (allItemsRefunded && Boolean.TRUE.equals(request.refundShipping()) && order.getShippingFee() != null) {
            refundDelta = refundDelta.add(order.getShippingFee());
        }

        BigDecimal maxRefundable = order.getPaidAmount()
            .subtract(order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO)
            .max(BigDecimal.ZERO);
        if (refundDelta.compareTo(maxRefundable) > 0) {
            refundDelta = maxRefundable;
        }

        order.addPartialRefund(refundDelta, refundMethod, reason, now, allItemsRefunded);
        SaleOrderEntity saved = orderRepo.save(order);
        SaleOrderResponse response = support.loadSingleResponse(saved, shop);
        if (response.customer() != null) {
            support.enqueueCustomerEmail(
                shopId, "SALE_PARTIAL_REFUND", saved.getId(), response.customer().email(), response.customer().name(),
                "[" + shop.name() + "] Xác nhận hoàn trả đơn mua #" + saved.getPublicCode(),
                "Đơn mua #" + saved.getPublicCode() + " đã được hoàn tiền " + refundDelta.toPlainString()
                    + " đ (" + refundMethod + "). Lý do: " + reason + "."
            );
        }
        return response;
    }

    private void enforceReturnWindow(
        SaleOrderEntity order, int windowDays, Instant now, boolean overrideWindow, ShopRoleCode actorRole
    ) {
        if (windowDays <= 0) {
            return;
        }
        Instant anchor = order.getCompletedAt() != null ? order.getCompletedAt() : order.getPaidAt();
        if (anchor == null) {
            return;
        }
        Instant deadline = anchor.plus(windowDays, ChronoUnit.DAYS);
        if (now.isAfter(deadline)) {
            if (overrideWindow && actorRole.hasAtLeast(ShopRoleCode.OWNER)) {
                return;
            }
            throw new BusinessRuleException(
                "RETURN_WINDOW_EXPIRED",
                "Đơn mua đã quá thời hạn đổi trả " + windowDays + " ngày. Chỉ Chủ cửa hàng (OWNER) mới được ghi đè hoàn trả."
            );
        }
    }

    private SaleOrderResponse reportTransferCore(
        SaleOrderEntity order, CustomerDirectoryApi.CustomerInfo customer, ShopDirectory.ShopOperationalInfo shop, String proofRef
    ) {
        Instant now = Instant.now(clock);
        if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
            throw new BusinessRuleException("COD_NO_TRANSFER_NEEDED", "Đơn COD thanh toán khi nhận hàng, không cần báo chuyển khoản.");
        }
        if (order.getStatus() == SaleOrderStatus.PENDING_PAYMENT && order.getTransferReportedAt() != null) {
            return support.toResponse(order, itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()), customer, shop, null);
        }
        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new BusinessRuleException("INVALID_ORDER_STATE", "Đơn mua không ở trạng thái chờ thanh toán");
        }
        if (order.getHoldExpiresAt() != null && !now.isBefore(order.getHoldExpiresAt())) {
            holdExpirationService.expireLockedOrderInCurrentTx(order, now);
            throw new ExpiredHoldException("Thời gian giữ hàng 30 phút đã hết hạn, vui lòng đặt lại đơn mới");
        }

        Instant verificationExpiresAt = now.plus(Math.max(1, shop.verificationHoldHours()), ChronoUnit.HOURS);
        order.reportTransfer(proofRef, now, verificationExpiresAt);
        SaleOrderEntity saved = orderRepo.save(order);
        shopNotificationApi.notifyShopStaff(
            saved.getShopId(), "SALE_TRANSFER_REPORTED", saved.getId(),
            Map.of(
                "title", "Báo chuyển khoản đơn mua #" + saved.getPublicCode(),
                "message", customer.contactName() + " đã báo chuyển khoản thanh toán đơn mua" + (proofRef != null ? " (" + proofRef + ")" : "") + ".",
                "orderId", saved.getId().toString(),
                "publicCode", saved.getPublicCode(),
                "targetPath", "/dashboard/" + shop.slug() + "/orders?tab=sales"
            )
        );
        return support.toResponse(saved, itemRepo.findAllByShopIdAndOrderId(saved.getShopId(), saved.getId()), customer, shop, null);
    }

    private SaleOrderResponse cancelPendingOrderCore(
        SaleOrderEntity order, CustomerDirectoryApi.CustomerInfo customer, ShopDirectory.ShopOperationalInfo shop, String reason
    ) {
        if (order.getStatus() != SaleOrderStatus.PENDING_PAYMENT) {
            throw new ConflictException("INVALID_ORDER_STATE", "Chỉ có thể tự hủy đơn khi đang ở trạng thái chờ thanh toán.");
        }
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId()).stream()
            .sorted(Comparator.comparing(SaleOrderItemEntity::getVariantId))
            .toList();
        for (SaleOrderItemEntity item : items) {
            saleStockApi.releaseReservation(order.getShopId(), item.getVariantId(), item.getQuantity());
        }
        order.markCancelled(reason, Instant.now(clock));
        return support.toResponse(orderRepo.save(order), items, customer, shop, null);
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
}
