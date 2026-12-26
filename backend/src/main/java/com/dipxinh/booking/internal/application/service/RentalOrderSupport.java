package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import com.dipxinh.booking.internal.domain.RentalPricingAndSettlementPolicy;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyEntity;
import com.dipxinh.booking.internal.infrastructure.entity.OrderIdempotencyKeyId;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderItemEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataOrderIdempotencyKeyRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.booking.internal.web.dto.AccessoryCheckItem;
import com.dipxinh.booking.internal.web.dto.CustomerSummaryResponse;
import com.dipxinh.booking.internal.web.dto.RentalOrderResponse;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.TrackingTokenUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * Shared package-internal helpers for rental order mapping, idempotency keys,
 * public tracking verification, audit logging, and customer emails.
 */
@Component
class RentalOrderSupport {

    private final ShopDirectory shopDirectory;
    private final RentalStockApi rentalStockApi;
    private final EmailOutboxApi emailOutboxApi;
    private final SpringDataCustomerProfileRepository customerRepo;
    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final SpringDataOrderIdempotencyKeyRepository idempotencyRepo;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    RentalOrderSupport(
        ShopDirectory shopDirectory,
        RentalStockApi rentalStockApi,
        EmailOutboxApi emailOutboxApi,
        SpringDataCustomerProfileRepository customerRepo,
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        SpringDataOrderIdempotencyKeyRepository idempotencyRepo,
        JdbcTemplate jdbcTemplate,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.rentalStockApi = rentalStockApi;
        this.emailOutboxApi = emailOutboxApi;
        this.customerRepo = customerRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    ShopDirectory.ShopOperationalInfo loadShopOperationalInfo(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    RentalOrderEntity lockOrderForShop(UUID shopId, UUID orderId) {
        return orderRepo.findForUpdateByShopIdAndId(shopId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn thuê"));
    }

    CustomerProfileEntity loadCustomer(UUID customerId) {
        return customerRepo.findById(customerId)
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy thông tin khách hàng"));
    }

    CustomerSummaryResponse toCustomerSummary(CustomerProfileEntity c) {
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

    Optional<RentalOrderResponse> findIdempotentOrder(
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

    void recordIdempotencyKey(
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

    void verifyPublicOrderAccess(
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

    void recordAuditLog(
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
                shopId, actorUserId, action, aggregateType, aggregateId, beforeJson, afterJson
            );
        } catch (Exception ignored) {
            // Audit log serialization fallback
        }
    }

    void enqueueCustomerEmail(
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
        String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(customer.getContactName())
            + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(bodyText) + "</p>";
        emailOutboxApi.enqueueEmail(shopId, eventType, orderId, customer.getContactEmail(), subject, html, bodyText);
    }

    BigDecimal calculateSuggestedLateFee(
        RentalOrderEntity order,
        List<RentalOrderItemEntity> items,
        int graceMinutes,
        Instant atTime
    ) {
        BigDecimal extraPerDayTotal = items.stream()
            .map(i -> i.getRentalExtraDayPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(
            order.getReturnDueAt(),
            atTime,
            graceMinutes,
            extraPerDayTotal
        );
    }

    RentalOrderResponse toResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        return toResponse(order, customer, shop, null);
    }

    RentalOrderResponse toResponse(
        RentalOrderEntity order,
        CustomerProfileEntity customer,
        ShopDirectory.ShopOperationalInfo shop,
        String trackingToken
    ) {
        List<RentalOrderItemEntity> items = itemRepo.findAllByShopIdAndOrderId(order.getShopId(), order.getId());
        return buildResponse(order, customer, items, shop, Instant.now(clock), trackingToken, null);
    }

    RentalOrderResponse buildResponse(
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
            case SETTLEMENT_PENDING, COMPLETED -> order.getReturnedAt() != null
                ? calculateSuggestedLateFee(order, items, graceMinutes, order.getReturnedAt())
                : order.getLateFee();
            default -> BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        };

        CustomerSummaryResponse customerDto = customer != null ? toCustomerSummary(customer) : null;
        Map<UUID, List<RentalStockApi.AssignedUnitInfo>> assignedByItem = assignedByItemOverride != null
            ? assignedByItemOverride
            : rentalStockApi.findAssignedUnitsByOrder(order.getShopId(), order.getId());

        List<RentalOrderResponse.OrderItemResponse> itemDtos = items.stream()
            .map(i -> new RentalOrderResponse.OrderItemResponse(
                i.getId(), i.getVariantId(), i.getProductId(), i.getProductTitle(),
                i.getVariantSku(), i.getSizeLabel(), i.getColorLabel(), i.getQuantity(),
                i.getRentalBasePrice(), i.getRentalBaseDays(), i.getRentalExtraDayPrice(),
                i.getDepositPerUnit(), i.getLineRentalTotal(), i.getLineDepositTotal(),
                assignedByItem.getOrDefault(i.getId(), List.of()).stream()
                    .map(u -> new RentalOrderResponse.AssignedUnitDto(
                        u.unitId(), u.unitCode(), u.physicalCondition(), u.returnCondition()
                    ))
                    .toList()
            ))
            .toList();

        return new RentalOrderResponse(
            order.getId(), order.getShopId(),
            shop != null ? shop.name() : null, shop != null ? shop.slug() : null,
            order.getPublicCode(), trackingToken, order.getStatus().name(), order.getHoldStage().name(),
            order.getChannel().name(), order.getHoldExpiresAt(), order.getVerificationExpiresAt(), order.getTransferReportedAt(),
            order.getTransferProofRef(), order.getPickupAt(), order.getReturnDueAt(), order.getBlockEndAt(),
            order.getPickupMethod(), order.getReturnMethod(), order.getDeliveryAddress(), order.getDeliveryFee(),
            order.getAlterationNote(), deserializeChecklist(order.getAccessoriesChecklist()),
            order.getRentalAmount(), order.getAdvanceRequired(), order.getAdvancePaid(),
            order.getRentalPaid(), order.getDepositRequired(), order.getDepositCollected(),
            order.getLateFee(), suggestedLateFee, order.getDamageFee(), order.getDepositRefunded(),
            order.getExtraChargeCollected(), order.getExtraChargeDue(), order.getSettlementNote(),
            order.getCreatedAt(), order.getConfirmedAt(), order.getHandedOverAt(), order.getReturnedAt(),
            order.getSettledAt(), order.getCancelledAt(), order.getCancelReason(), order.getBufferReleasedAt(),
            order.getNoShowNotifiedAt(),
            shop != null ? shop.bankAccountInfo() : "{}", customerDto, itemDtos
        );
    }

    List<AccessoryCheckItem> parseProductAccessories(String rawJson, int orderQty) {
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

    String serializeChecklist(List<AccessoryCheckItem> items) {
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

    static String validateIdempotencyKey(String key) {
        String trimmed = key.trim();
        if (trimmed.length() > 80) {
            throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key tối đa 80 ký tự.");
        }
        return trimmed;
    }

    static String validatePaymentMethod(String raw) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!"CASH".equals(normalized) && !"BANK_TRANSFER".equals(normalized)) {
            throw new BusinessRuleException("INVALID_PAYMENT_METHOD", "Phương thức thanh toán phải là CASH hoặc BANK_TRANSFER.");
        }
        return normalized;
    }

    static String normalizePickupMethod(String raw) {
        if (raw != null && "LOCAL_DELIVERY".equalsIgnoreCase(raw.trim())) {
            return "LOCAL_DELIVERY";
        }
        return "IN_STORE";
    }

    static String normalizeReturnMethod(String raw) {
        if (raw != null && "LOCAL_COLLECTION".equalsIgnoreCase(raw.trim())) {
            return "LOCAL_COLLECTION";
        }
        return "IN_STORE";
    }

    static RentalOrderStatus parseStatus(String raw) {
        try {
            return RentalOrderStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_ORDER_STATUS", "Trạng thái đơn thuê không hợp lệ: " + raw);
        }
    }

    static String effectiveKey(String idempotencyKey, UUID orderId, String operation) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            return operation + ":" + idempotencyKey.trim();
        }
        return "AUTO:" + orderId + ":" + operation;
    }
}
