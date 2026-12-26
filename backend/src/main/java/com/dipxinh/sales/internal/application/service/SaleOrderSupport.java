package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleIdempotencyKeyId;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderItemEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleIdempotencyKeyRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.sales.internal.web.dto.SaleOrderResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.TrackingTokenUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

@Component
class SaleOrderSupport {

    private final ShopDirectory shopDirectory;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final EmailOutboxApi emailOutboxApi;
    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final SpringDataSaleIdempotencyKeyRepository idempotencyRepo;

    SaleOrderSupport(
        ShopDirectory shopDirectory,
        CustomerDirectoryApi customerDirectoryApi,
        EmailOutboxApi emailOutboxApi,
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        SpringDataSaleIdempotencyKeyRepository idempotencyRepo
    ) {
        this.shopDirectory = shopDirectory;
        this.customerDirectoryApi = customerDirectoryApi;
        this.emailOutboxApi = emailOutboxApi;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.idempotencyRepo = idempotencyRepo;
    }

    ShopDirectory.ShopOperationalInfo loadShopOperationalInfo(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    Optional<SaleOrderResponse> findIdempotentOrder(
        UUID shopId, String operation, String idempotencyKey, UUID actorUserId, UUID targetOrderId,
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

    void recordIdempotencyKey(UUID shopId, String operation, String key, UUID orderId, UUID actorUserId, UUID targetOrderId, Instant now) {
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

    void verifyPublicOrderAccess(
        SaleOrderEntity order, CustomerDirectoryApi.CustomerInfo customer, String customerPhone, String trackingToken
    ) {
        boolean tokenMatch = TrackingTokenUtils.matchesHash(trackingToken, order.getTrackingTokenHash());
        String normInputPhone = PhoneNormalizer.normalize(customerPhone);
        String normCustomerPhone = PhoneNormalizer.normalize(customer.contactPhone());
        boolean phoneMatch = normInputPhone != null && normInputPhone.equals(normCustomerPhone);
        if (!tokenMatch && !phoneMatch) {
            throw new ResourceNotFoundException("SALE_ORDER_NOT_FOUND", "Không tìm thấy đơn mua hàng khớp với thông tin đã nhập");
        }
    }

    void enqueueCustomerEmail(UUID shopId, String eventType, UUID orderId, String toEmail, String name, String subject, String text) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(name)
            + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
        emailOutboxApi.enqueueEmail(shopId, eventType, orderId, toEmail, subject, html, text);
    }

    SaleOrderResponse loadSingleResponse(SaleOrderEntity order, ShopDirectory.ShopOperationalInfo shop) {
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(order.getCustomerId()).orElse(null);
        List<SaleOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return toResponse(order, items, customer, shop, null);
    }

    SaleOrderResponse toResponse(
        SaleOrderEntity order, List<SaleOrderItemEntity> items,
        CustomerDirectoryApi.CustomerInfo customer, ShopDirectory.ShopOperationalInfo shop
    ) {
        return toResponse(order, items, customer, shop, null);
    }

    SaleOrderResponse toResponse(
        SaleOrderEntity order, List<SaleOrderItemEntity> items,
        CustomerDirectoryApi.CustomerInfo customer, ShopDirectory.ShopOperationalInfo shop, String trackingToken
    ) {
        return new SaleOrderResponse(
            order.getId(), order.getShopId(),
            shop != null ? shop.slug() : null, shop != null ? shop.name() : null,
            shop != null ? shop.bankAccountInfo() : null,
            order.getPublicCode(), trackingToken, order.getChannel().name(), order.getStatus().name(),
            order.getPickupMethod(), order.getDeliveryAddress(), order.getCustomerNote(),
            customer != null
                ? new SaleOrderResponse.CustomerSummary(customer.id(), customer.contactName(), customer.contactPhone(), customer.contactEmail())
                : null,
            order.getSubtotalAmount(), order.getShippingFee(), order.getTotalAmount(), order.getPaidAmount(),
            order.getPaymentMethod(), order.getHoldExpiresAt(), order.getTransferReportedAt(), order.getTransferProofRef(),
            order.getCodConfirmedAt(), order.getPaidAt(), order.getCompletedAt(), order.getCancelledAt(), order.getCancelReason(),
            order.getRefundedAmount(), order.getRefundedAt(), order.getRefundMethod(), order.getCreatedAt(),
            items.stream()
                .map(i -> new SaleOrderResponse.LineItemResponse(
                    i.getId(), i.getVariantId(), i.getProductId(), i.getProductTitle(),
                    i.getVariantSku(), i.getSizeLabel(), i.getColorLabel(),
                    i.getQuantity(), i.getRefundedQuantity(), i.getUnitSalePrice(), i.getLineTotal()
                ))
                .toList()
        );
    }

    static String validateIdempotencyKey(String key) {
        String trimmed = key.trim();
        if (trimmed.length() > 80) {
            throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key tối đa 80 ký tự.");
        }
        return trimmed;
    }

    static String normalizePickupMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return "IN_STORE";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!"IN_STORE".equals(upper) && !"LOCAL_DELIVERY".equals(upper)) {
            throw new BusinessRuleException("INVALID_PICKUP_METHOD", "Hình thức nhận hàng phải là IN_STORE hoặc LOCAL_DELIVERY");
        }
        return upper;
    }

    static String normalizeAddress(String pickupMethod, String rawAddress) {
        String trimmed = trimOrNull(rawAddress);
        if ("LOCAL_DELIVERY".equals(pickupMethod) && trimmed == null) {
            throw new BusinessRuleException("DELIVERY_ADDRESS_REQUIRED", "Vui lòng nhập địa chỉ giao hàng");
        }
        return trimmed;
    }

    static String normalizeStorefrontPaymentMethod(String raw) {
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

    static String normalizePaymentMethod(String raw, String fallback) {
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

    static String trimOrNull(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
