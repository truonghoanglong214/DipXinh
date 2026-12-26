package com.dipxinh.booking.internal.infrastructure.entity;

import com.dipxinh.booking.internal.domain.OrderChannel;
import com.dipxinh.booking.internal.domain.RentalHoldStage;
import com.dipxinh.booking.internal.domain.RentalOrderStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "rental_orders",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_rental_orders_shop_id", columnNames = {"shop_id", "id"}),
        @UniqueConstraint(name = "uk_rental_orders_shop_code", columnNames = {"shop_id", "public_code"})
    }
)
public class RentalOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "public_code", nullable = false, length = 60)
    private String publicCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private RentalOrderStatus status = RentalOrderStatus.PENDING_PAYMENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 24)
    private OrderChannel channel = OrderChannel.STOREFRONT;

    @Enumerated(EnumType.STRING)
    @Column(name = "hold_stage", nullable = false, length = 32)
    private RentalHoldStage holdStage = RentalHoldStage.AWAITING_TRANSFER;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Column(name = "verification_expires_at")
    private Instant verificationExpiresAt;

    @Column(name = "transfer_reported_at")
    private Instant transferReportedAt;

    @Column(name = "transfer_proof_ref", length = 160)
    private String transferProofRef;

    @Column(name = "event_at")
    private Instant eventAt;

    @Column(name = "pickup_at", nullable = false)
    private Instant pickupAt;

    @Column(name = "return_due_at", nullable = false)
    private Instant returnDueAt;

    @Column(name = "block_end_at")
    private Instant blockEndAt;

    @Column(name = "pickup_method", nullable = false, length = 24)
    private String pickupMethod = "IN_STORE";

    @Column(name = "return_method", nullable = false, length = 24)
    private String returnMethod = "IN_STORE";

    @Column(name = "delivery_address", columnDefinition = "text")
    private String deliveryAddress;

    @Column(name = "delivery_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    @Column(name = "alteration_note", columnDefinition = "text")
    private String alterationNote;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "accessories_checklist", nullable = false, columnDefinition = "jsonb")
    private String accessoriesChecklist = "[]";

    @Column(name = "rental_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal rentalAmount = BigDecimal.ZERO;

    @Column(name = "services_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal servicesAmount = BigDecimal.ZERO;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "char(3)")
    private String currency = "VND";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cancellation_policy_snapshot", nullable = false, columnDefinition = "jsonb")
    private String cancellationPolicySnapshot = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "price_snapshot", nullable = false, columnDefinition = "jsonb")
    private String priceSnapshot = "{}";

    @Column(name = "advance_required", nullable = false, precision = 14, scale = 2)
    private BigDecimal advanceRequired = BigDecimal.ZERO;

    @Column(name = "advance_paid", nullable = false, precision = 14, scale = 2)
    private BigDecimal advancePaid = BigDecimal.ZERO;

    @Column(name = "rental_paid", nullable = false, precision = 14, scale = 2)
    private BigDecimal rentalPaid = BigDecimal.ZERO;

    @Column(name = "deposit_required", nullable = false, precision = 14, scale = 2)
    private BigDecimal depositRequired = BigDecimal.ZERO;

    @Column(name = "deposit_collected", nullable = false, precision = 14, scale = 2)
    private BigDecimal depositCollected = BigDecimal.ZERO;

    @Column(name = "late_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal lateFee = BigDecimal.ZERO;

    @Column(name = "damage_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal damageFee = BigDecimal.ZERO;

    @Column(name = "deposit_refunded", nullable = false, precision = 14, scale = 2)
    private BigDecimal depositRefunded = BigDecimal.ZERO;

    @Column(name = "extra_charge_collected", nullable = false, precision = 14, scale = 2)
    private BigDecimal extraChargeCollected = BigDecimal.ZERO;

    @Column(name = "extra_charge_due", nullable = false, precision = 14, scale = 2)
    private BigDecimal extraChargeDue = BigDecimal.ZERO;

    @Column(name = "settlement_note", columnDefinition = "text")
    private String settlementNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "handed_over_at")
    private Instant handedOverAt;

    @Column(name = "handed_over_by")
    private UUID handedOverBy;

    @Column(name = "returned_at")
    private Instant returnedAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "settled_by")
    private UUID settledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", columnDefinition = "text")
    private String cancelReason;

    @Column(name = "buffer_released_at")
    private Instant bufferReleasedAt;

    @Column(name = "no_show_notified_at")
    private Instant noShowNotifiedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "tracking_token_hash", length = 64)
    private String trackingTokenHash;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected RentalOrderEntity() {}

    public RentalOrderEntity(
        UUID shopId,
        UUID customerId,
        String publicCode,
        OrderChannel channel,
        Instant holdExpiresAt,
        Instant pickupAt,
        Instant returnDueAt,
        Instant blockEndAt,
        String pickupMethod,
        String returnMethod,
        String deliveryAddress,
        BigDecimal deliveryFee,
        String alterationNote,
        String accessoriesChecklist,
        BigDecimal rentalAmount,
        BigDecimal advanceRequired,
        BigDecimal depositRequired,
        Instant createdAt
    ) {
        this.shopId = shopId;
        this.customerId = customerId;
        this.publicCode = publicCode;
        this.status = RentalOrderStatus.PENDING_PAYMENT;
        this.channel = channel;
        this.holdStage = RentalHoldStage.AWAITING_TRANSFER;
        this.holdExpiresAt = holdExpiresAt;
        this.pickupAt = pickupAt;
        this.returnDueAt = returnDueAt;
        this.blockEndAt = blockEndAt;
        this.pickupMethod = pickupMethod != null ? pickupMethod : "IN_STORE";
        this.returnMethod = returnMethod != null ? returnMethod : "IN_STORE";
        this.deliveryAddress = deliveryAddress;
        this.deliveryFee = deliveryFee != null ? deliveryFee : BigDecimal.ZERO;
        this.servicesAmount = this.deliveryFee;
        this.alterationNote = alterationNote;
        this.accessoriesChecklist = accessoriesChecklist != null ? accessoriesChecklist : "[]";
        this.rentalAmount = rentalAmount != null ? rentalAmount : BigDecimal.ZERO;
        this.advanceRequired = advanceRequired != null ? advanceRequired : BigDecimal.ZERO;
        this.depositRequired = depositRequired != null ? depositRequired : BigDecimal.ZERO;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public void reportTransfer(String proofRef, Instant reportedAt, Instant verificationExpiresAt) {
        this.holdStage = RentalHoldStage.AWAITING_VERIFICATION;
        this.transferReportedAt = reportedAt;
        this.transferProofRef = proofRef;
        this.verificationExpiresAt = verificationExpiresAt;
    }

    public void confirmAdvance(BigDecimal paidAmount, Instant confirmedAt) {
        this.status = RentalOrderStatus.CONFIRMED;
        this.holdStage = RentalHoldStage.CONFIRMED;
        this.advancePaid = paidAmount;
        this.rentalPaid = paidAmount;
        this.confirmedAt = confirmedAt;
    }

    public void handover(
        BigDecimal totalRentalPaid,
        BigDecimal depositCollected,
        String accessoriesChecklistJson,
        UUID actorUserId,
        Instant handedOverAt
    ) {
        this.status = RentalOrderStatus.IN_PROGRESS;
        this.rentalPaid = totalRentalPaid;
        this.depositCollected = depositCollected;
        if (accessoriesChecklistJson != null && !accessoriesChecklistJson.isBlank()) {
            this.accessoriesChecklist = accessoriesChecklistJson;
        }
        this.handedOverBy = actorUserId;
        this.handedOverAt = handedOverAt;
    }

    public void returnAndSettle(
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal depositRefunded,
        BigDecimal extraChargeCollected,
        BigDecimal extraChargeDue,
        String settlementNote,
        String accessoriesChecklistJson,
        UUID actorUserId,
        Instant returnedAt,
        Instant blockEndAt
    ) {
        BigDecimal safeDue = extraChargeDue != null ? extraChargeDue : BigDecimal.ZERO;
        this.status = safeDue.compareTo(BigDecimal.ZERO) > 0
            ? RentalOrderStatus.SETTLEMENT_PENDING
            : RentalOrderStatus.COMPLETED;
        this.lateFee = lateFee;
        this.damageFee = damageFee;
        this.depositRefunded = depositRefunded;
        this.extraChargeCollected = extraChargeCollected;
        this.extraChargeDue = safeDue;
        this.settlementNote = settlementNote;
        if (accessoriesChecklistJson != null && !accessoriesChecklistJson.isBlank()) {
            this.accessoriesChecklist = accessoriesChecklistJson;
        }
        this.returnedAt = returnedAt;
        if (safeDue.compareTo(BigDecimal.ZERO) == 0) {
            this.settledAt = returnedAt;
        }
        this.settledBy = actorUserId;
        this.blockEndAt = blockEndAt;
    }

    public void collectDebt(BigDecimal paidAmount, String note, UUID actorUserId, Instant now) {
        this.extraChargeCollected = this.extraChargeCollected.add(paidAmount);
        this.extraChargeDue = this.extraChargeDue.subtract(paidAmount).max(BigDecimal.ZERO);
        if (note != null && !note.isBlank()) {
            String trimmed = note.trim();
            this.settlementNote = (this.settlementNote != null && !this.settlementNote.isBlank())
                ? this.settlementNote + " | Thu nợ: " + trimmed
                : "Thu nợ: " + trimmed;
        }
        if (this.extraChargeDue.compareTo(BigDecimal.ZERO) == 0) {
            this.status = RentalOrderStatus.COMPLETED;
            this.settledAt = now;
            this.settledBy = actorUserId;
        }
    }

    public void releaseBufferEarly(Instant now) {
        this.blockEndAt = now;
        this.bufferReleasedAt = now;
    }

    public void cancel(String reason, Instant cancelledAt) {
        this.status = RentalOrderStatus.CANCELLED;
        this.holdStage = RentalHoldStage.RELEASED;
        this.cancelReason = reason;
        this.cancelledAt = cancelledAt;
        this.blockEndAt = cancelledAt;
    }

    public void expire(Instant now) {
        this.status = RentalOrderStatus.EXPIRED;
        this.holdStage = RentalHoldStage.RELEASED;
        this.blockEndAt = now;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getCustomerId() { return customerId; }
    public String getPublicCode() { return publicCode; }
    public RentalOrderStatus getStatus() { return status; }
    public OrderChannel getChannel() { return channel; }
    public RentalHoldStage getHoldStage() { return holdStage; }
    public Instant getHoldExpiresAt() { return holdExpiresAt; }
    public Instant getVerificationExpiresAt() { return verificationExpiresAt; }
    public Instant getTransferReportedAt() { return transferReportedAt; }
    public String getTransferProofRef() { return transferProofRef; }
    public Instant getEventAt() { return eventAt; }
    public Instant getPickupAt() { return pickupAt; }
    public Instant getReturnDueAt() { return returnDueAt; }
    public Instant getBlockEndAt() { return blockEndAt; }
    public String getPickupMethod() { return pickupMethod; }
    public String getReturnMethod() { return returnMethod; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public BigDecimal getDeliveryFee() { return deliveryFee; }
    public String getAlterationNote() { return alterationNote; }
    public String getAccessoriesChecklist() { return accessoriesChecklist; }
    public BigDecimal getRentalAmount() { return rentalAmount; }
    public BigDecimal getServicesAmount() { return servicesAmount; }
    public String getCurrency() { return currency; }
    public BigDecimal getAdvanceRequired() { return advanceRequired; }
    public BigDecimal getAdvancePaid() { return advancePaid; }
    public BigDecimal getRentalPaid() { return rentalPaid; }
    public BigDecimal getDepositRequired() { return depositRequired; }
    public BigDecimal getDepositCollected() { return depositCollected; }
    public BigDecimal getLateFee() { return lateFee; }
    public BigDecimal getDamageFee() { return damageFee; }
    public BigDecimal getDepositRefunded() { return depositRefunded; }
    public BigDecimal getExtraChargeCollected() { return extraChargeCollected; }
    public BigDecimal getExtraChargeDue() { return extraChargeDue; }
    public String getSettlementNote() { return settlementNote; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getHandedOverAt() { return handedOverAt; }
    public UUID getHandedOverBy() { return handedOverBy; }
    public Instant getReturnedAt() { return returnedAt; }
    public Instant getSettledAt() { return settledAt; }
    public UUID getSettledBy() { return settledBy; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public Instant getBufferReleasedAt() { return bufferReleasedAt; }
    public Instant getNoShowNotifiedAt() { return noShowNotifiedAt; }
    public String getTrackingTokenHash() { return trackingTokenHash; }
    public void setTrackingTokenHash(String trackingTokenHash) { this.trackingTokenHash = trackingTokenHash; }
    public long getVersion() { return version; }
}
