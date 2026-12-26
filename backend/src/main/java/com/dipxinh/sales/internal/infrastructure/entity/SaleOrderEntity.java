package com.dipxinh.sales.internal.infrastructure.entity;

import com.dipxinh.sales.internal.domain.SaleChannel;
import com.dipxinh.sales.internal.domain.SaleOrderStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sale_orders")
public class SaleOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "public_code", nullable = false, length = 60)
    private String publicCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 24)
    private SaleChannel channel = SaleChannel.STOREFRONT;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SaleOrderStatus status = SaleOrderStatus.PENDING_PAYMENT;

    @Column(name = "pickup_method", nullable = false, length = 24)
    private String pickupMethod = "IN_STORE";

    @Column(name = "delivery_address", columnDefinition = "text")
    private String deliveryAddress;

    @Column(name = "customer_note", columnDefinition = "text")
    private String customerNote;

    @Column(name = "subtotal_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotalAmount = BigDecimal.ZERO;

    @Column(name = "shipping_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "payment_method", nullable = false, length = 24)
    private String paymentMethod = "BANK_TRANSFER";

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Column(name = "transfer_reported_at")
    private Instant transferReportedAt;

    @Column(name = "transfer_proof_ref", length = 160)
    private String transferProofRef;

    @Column(name = "cod_confirmed_at")
    private Instant codConfirmedAt;

    @Column(name = "cod_confirmed_by")
    private UUID codConfirmedBy;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "paid_verified_by")
    private UUID paidVerifiedBy;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by")
    private UUID completedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", columnDefinition = "text")
    private String cancelReason;

    @Column(name = "refunded_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "refund_method", length = 24)
    private String refundMethod;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "tracking_token_hash", length = 64)
    private String trackingTokenHash;

    @Version
    @Column(name = "version", nullable = false)
    private long version = 0L;

    protected SaleOrderEntity() {}

    public SaleOrderEntity(
        UUID shopId,
        UUID customerId,
        String publicCode,
        SaleChannel channel,
        SaleOrderStatus status,
        String pickupMethod,
        String deliveryAddress,
        String customerNote,
        BigDecimal subtotalAmount,
        BigDecimal shippingFee,
        BigDecimal totalAmount,
        String paymentMethod,
        Instant holdExpiresAt,
        UUID createdBy,
        Instant createdAt
    ) {
        this.shopId = shopId;
        this.customerId = customerId;
        this.publicCode = publicCode;
        this.channel = channel;
        this.status = status;
        this.pickupMethod = pickupMethod != null ? pickupMethod : "IN_STORE";
        this.deliveryAddress = deliveryAddress;
        this.customerNote = customerNote;
        this.subtotalAmount = subtotalAmount;
        this.shippingFee = shippingFee;
        this.totalAmount = totalAmount;
        this.paymentMethod = paymentMethod != null ? paymentMethod : "BANK_TRANSFER";
        this.holdExpiresAt = holdExpiresAt;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void reportTransfer(String proofRef, Instant reportedAt, Instant verificationExpiresAt) {
        this.transferReportedAt = reportedAt;
        this.holdExpiresAt = verificationExpiresAt;
        if (proofRef != null && !proofRef.isBlank()) {
            this.transferProofRef = proofRef.trim();
        }
    }

    public void confirmCod(UUID actorUserId, Instant confirmedAt) {
        this.codConfirmedAt = confirmedAt;
        this.codConfirmedBy = actorUserId;
        this.holdExpiresAt = null;
    }

    public void markPaid(String method, String proofRef, UUID verifiedBy, Instant paidAt) {
        this.status = SaleOrderStatus.PAID;
        if (method != null && !method.isBlank()) {
            this.paymentMethod = method;
        }
        if (proofRef != null && !proofRef.isBlank()) {
            this.transferProofRef = proofRef.trim();
        }
        this.paidAmount = this.totalAmount;
        this.paidAt = paidAt;
        this.paidVerifiedBy = verifiedBy;
    }

    public void markCompleted(UUID actorUserId, Instant completedAt) {
        this.status = SaleOrderStatus.COMPLETED;
        this.completedAt = completedAt;
        this.completedBy = actorUserId;
    }

    public void markCancelled(String reason, Instant cancelledAt) {
        this.status = SaleOrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = cancelledAt;
    }

    public void markCancelledWithRefund(String reason, BigDecimal refundedAmount, String refundMethod, Instant now) {
        this.status = SaleOrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
        this.refundedAmount = refundedAmount != null ? refundedAmount : BigDecimal.ZERO;
        this.refundedAt = now;
        this.refundMethod = refundMethod;
    }

    public void addPartialRefund(BigDecimal delta, String refundMethod, String reason, Instant now, boolean fullyRefunded) {
        BigDecimal safeDelta = delta != null ? delta : BigDecimal.ZERO;
        this.refundedAmount = (this.refundedAmount != null ? this.refundedAmount : BigDecimal.ZERO).add(safeDelta);
        this.refundedAt = now;
        this.refundMethod = refundMethod;
        if (fullyRefunded) {
            this.status = SaleOrderStatus.CANCELLED;
            this.cancelledAt = now;
            this.cancelReason = reason;
        }
    }

    public void markExpired() {
        this.status = SaleOrderStatus.EXPIRED;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getCustomerId() { return customerId; }
    public String getPublicCode() { return publicCode; }
    public SaleChannel getChannel() { return channel; }
    public SaleOrderStatus getStatus() { return status; }
    public String getPickupMethod() { return pickupMethod; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public String getCustomerNote() { return customerNote; }
    public BigDecimal getSubtotalAmount() { return subtotalAmount; }
    public BigDecimal getShippingFee() { return shippingFee; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public String getPaymentMethod() { return paymentMethod; }
    public Instant getHoldExpiresAt() { return holdExpiresAt; }
    public Instant getTransferReportedAt() { return transferReportedAt; }
    public String getTransferProofRef() { return transferProofRef; }
    public Instant getCodConfirmedAt() { return codConfirmedAt; }
    public UUID getCodConfirmedBy() { return codConfirmedBy; }
    public Instant getPaidAt() { return paidAt; }
    public UUID getPaidVerifiedBy() { return paidVerifiedBy; }
    public Instant getCompletedAt() { return completedAt; }
    public UUID getCompletedBy() { return completedBy; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public Instant getRefundedAt() { return refundedAt; }
    public String getRefundMethod() { return refundMethod; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public String getTrackingTokenHash() { return trackingTokenHash; }
    public void setTrackingTokenHash(String trackingTokenHash) { this.trackingTokenHash = trackingTokenHash; }
    public long getVersion() { return version; }
}
