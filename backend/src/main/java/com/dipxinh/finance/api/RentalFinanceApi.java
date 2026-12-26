package com.dipxinh.finance.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Public payment & deposit ledger contract exposed by the finance module for rental booking.
 */
public interface RentalFinanceApi {

    void recordAdvancePayment(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        String externalReference,
        UUID verifiedByUserId,
        String idempotencyKey
    );

    void recordHandoverCollection(
        UUID shopId,
        UUID orderId,
        BigDecimal rentalBalanceAmount,
        BigDecimal depositAmount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey
    );

    default void recordReturnSettlement(
        UUID shopId,
        UUID orderId,
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal depositRefunded,
        BigDecimal extraChargeCollected,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey
    ) {
        recordReturnSettlement(
            shopId,
            orderId,
            lateFee,
            damageFee,
            depositRefunded,
            extraChargeCollected,
            method,
            "CASH",
            verifiedByUserId,
            idempotencyKey
        );
    }

    default void recordReturnSettlement(
        UUID shopId,
        UUID orderId,
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal depositRefunded,
        BigDecimal extraChargeCollected,
        String refundMethod,
        String extraChargeMethod,
        UUID verifiedByUserId,
        String idempotencyKey
    ) {
        recordReturnSettlement(
            shopId, orderId, lateFee, damageFee, depositRefunded,
            extraChargeCollected, refundMethod, extraChargeMethod,
            verifiedByUserId, idempotencyKey, true
        );
    }

    void recordReturnSettlement(
        UUID shopId,
        UUID orderId,
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal depositRefunded,
        BigDecimal extraChargeCollected,
        String refundMethod,
        String extraChargeMethod,
        UUID verifiedByUserId,
        String idempotencyKey,
        boolean closeDepositAccount
    );

    void recordDebtCollection(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey,
        boolean closeDepositAccount
    );

    void recordAdvanceRefund(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey
    );
}
