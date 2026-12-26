package com.dipxinh.finance.internal.application.service;

import com.dipxinh.finance.api.RentalFinanceApi;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class DefaultRentalFinanceApi implements RentalFinanceApi {

    private final JdbcTemplate jdbcTemplate;
    private final EntityManager entityManager;
    private final Clock clock;

    public DefaultRentalFinanceApi(JdbcTemplate jdbcTemplate, EntityManager entityManager, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAdvancePayment(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        String externalReference,
        UUID verifiedByUserId,
        String idempotencyKey
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        entityManager.flush();
        Instant now = Instant.now(clock);
        insertPaymentTransaction(
            shopId,
            orderId,
            "COLLECTION",
            "ADVANCE",
            normalizeMethod(method),
            amount,
            idempotencyKey + ":ADVANCE",
            externalReference,
            verifiedByUserId,
            now
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordHandoverCollection(
        UUID shopId,
        UUID orderId,
        BigDecimal rentalBalanceAmount,
        BigDecimal depositAmount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey
    ) {
        entityManager.flush();
        Instant now = Instant.now(clock);
        String normalizedMethod = normalizeMethod(method);

        if (rentalBalanceAmount != null && rentalBalanceAmount.compareTo(BigDecimal.ZERO) > 0) {
            insertPaymentTransaction(
                shopId,
                orderId,
                "COLLECTION",
                "RENTAL_BALANCE",
                normalizedMethod,
                rentalBalanceAmount,
                idempotencyKey + ":RENTAL_BALANCE",
                null,
                verifiedByUserId,
                now
            );
        }

        UUID accountId = ensureDepositAccount(shopId, orderId, "OPEN");
        if (depositAmount != null && depositAmount.compareTo(BigDecimal.ZERO) > 0) {
            UUID txId = insertPaymentTransaction(
                shopId,
                orderId,
                "COLLECTION",
                "SECURITY_DEPOSIT",
                normalizedMethod,
                depositAmount,
                idempotencyKey + ":SECURITY_DEPOSIT",
                null,
                verifiedByUserId,
                now
            );
            insertDepositMovement(
                shopId,
                accountId,
                txId,
                "COLLECT",
                depositAmount,
                idempotencyKey + ":DEP_COLLECT",
                verifiedByUserId,
                now
            );
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordReturnSettlement(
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
    ) {
        entityManager.flush();
        Instant now = Instant.now(clock);
        String normalizedMethod = normalizeMethod(refundMethod);
        String normalizedExtraChargeMethod = normalizeMethod(
            extraChargeMethod != null && !extraChargeMethod.isBlank() ? extraChargeMethod : "CASH"
        );
        UUID accountId = ensureDepositAccount(shopId, orderId, closeDepositAccount ? "CLOSED" : "SETTLING");

        BigDecimal totalFees = (lateFee != null ? lateFee : BigDecimal.ZERO)
            .add(damageFee != null ? damageFee : BigDecimal.ZERO);
        BigDecimal extraCharge = extraChargeCollected != null ? extraChargeCollected : BigDecimal.ZERO;
        BigDecimal appliedFromDeposit = totalFees.subtract(extraCharge).max(BigDecimal.ZERO);

        if (appliedFromDeposit.compareTo(BigDecimal.ZERO) > 0) {
            insertDepositMovement(
                shopId,
                accountId,
                null,
                "APPLY_CHARGE",
                appliedFromDeposit.negate(),
                idempotencyKey + ":DEP_CHARGE",
                verifiedByUserId,
                now
            );
        }

        if (depositRefunded != null && depositRefunded.compareTo(BigDecimal.ZERO) > 0) {
            UUID refundTxId = insertPaymentTransaction(
                shopId,
                orderId,
                "REFUND",
                "DEPOSIT_REFUND",
                normalizedMethod,
                depositRefunded,
                idempotencyKey + ":DEP_REFUND_TX",
                null,
                verifiedByUserId,
                now
            );
            insertDepositMovement(
                shopId,
                accountId,
                refundTxId,
                "REFUND",
                depositRefunded.negate(),
                idempotencyKey + ":DEP_REFUND_MV",
                verifiedByUserId,
                now
            );
        }

        if (extraChargeCollected != null && extraChargeCollected.compareTo(BigDecimal.ZERO) > 0) {
            insertPaymentTransaction(
                shopId,
                orderId,
                "COLLECTION",
                "EXTRA_CHARGE",
                normalizedExtraChargeMethod,
                extraChargeCollected,
                idempotencyKey + ":EXTRA_CHARGE",
                null,
                verifiedByUserId,
                now
            );
        }

        String nextStatus = closeDepositAccount ? "CLOSED" : "SETTLING";
        jdbcTemplate.update(
            "UPDATE deposit_accounts SET status = ?, version = version + 1 WHERE shop_id = ? AND id = ?",
            nextStatus,
            shopId,
            accountId
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDebtCollection(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey,
        boolean closeDepositAccount
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        entityManager.flush();
        Instant now = Instant.now(clock);
        insertPaymentTransaction(
            shopId,
            orderId,
            "COLLECTION",
            "DEBT_COLLECTION",
            normalizeMethod(method),
            amount,
            idempotencyKey + ":DEBT_COLLECTION",
            null,
            verifiedByUserId,
            now
        );
        if (closeDepositAccount) {
            UUID accountId = ensureDepositAccount(shopId, orderId, "CLOSED");
            jdbcTemplate.update(
                "UPDATE deposit_accounts SET status = 'CLOSED', version = version + 1 WHERE shop_id = ? AND id = ?",
                shopId,
                accountId
            );
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAdvanceRefund(
        UUID shopId,
        UUID orderId,
        BigDecimal amount,
        String method,
        UUID verifiedByUserId,
        String idempotencyKey
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        entityManager.flush();
        insertPaymentTransaction(
            shopId,
            orderId,
            "REFUND",
            "ADVANCE_REFUND",
            normalizeMethod(method),
            amount,
            idempotencyKey + ":ADVANCE_REFUND",
            null,
            verifiedByUserId,
            Instant.now(clock)
        );
    }

    private UUID ensureDepositAccount(UUID shopId, UUID orderId, String initialStatus) {
        UUID existing = jdbcTemplate.query(
            "SELECT id FROM deposit_accounts WHERE shop_id = ? AND order_id = ?",
            rs -> rs.next() ? rs.getObject("id", UUID.class) : null,
            shopId,
            orderId
        );
        if (existing != null) {
            return existing;
        }
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
            """
            INSERT INTO deposit_accounts (id, shop_id, order_id, status, version)
            VALUES (?, ?, ?, ?, 0)
            ON CONFLICT (shop_id, order_id) DO NOTHING
            """,
            id,
            shopId,
            orderId,
            initialStatus
        );
        return jdbcTemplate.queryForObject(
            "SELECT id FROM deposit_accounts WHERE shop_id = ? AND order_id = ?",
            UUID.class,
            shopId,
            orderId
        );
    }

    private UUID insertPaymentTransaction(
        UUID shopId,
        UUID orderId,
        String kind,
        String purpose,
        String method,
        BigDecimal amount,
        String idempotencyKey,
        String externalReference,
        UUID verifiedByUserId,
        Instant now
    ) {
        UUID txId = UUID.randomUUID();
        Timestamp ts = Timestamp.from(now);
        jdbcTemplate.update(
            """
            INSERT INTO payment_transactions (
                id, shop_id, order_id, obligation_id, kind, purpose, method, status,
                amount, idempotency_key, external_reference, verified_by, verified_at, created_at
            )
            VALUES (?, ?, ?, NULL, ?, ?, ?, 'VERIFIED', ?, ?, ?, ?, ?, ?)
            ON CONFLICT (shop_id, idempotency_key) DO NOTHING
            """,
            txId,
            shopId,
            orderId,
            kind,
            purpose,
            method,
            amount,
            idempotencyKey,
            externalReference,
            verifiedByUserId,
            ts,
            ts
        );
        return jdbcTemplate.queryForObject(
            "SELECT id FROM payment_transactions WHERE shop_id = ? AND idempotency_key = ?",
            UUID.class,
            shopId,
            idempotencyKey
        );
    }

    private void insertDepositMovement(
        UUID shopId,
        UUID accountId,
        UUID transactionId,
        String movementType,
        BigDecimal signedAmount,
        String idempotencyKey,
        UUID recordedByUserId,
        Instant now
    ) {
        jdbcTemplate.update(
            """
            INSERT INTO deposit_movements (
                id, shop_id, account_id, transaction_id, incident_id,
                movement_type, signed_amount, idempotency_key, recorded_by, created_at
            )
            VALUES (?, ?, ?, ?, NULL, ?, ?, ?, ?, ?)
            ON CONFLICT (shop_id, idempotency_key) DO NOTHING
            """,
            UUID.randomUUID(),
            shopId,
            accountId,
            transactionId,
            movementType,
            signedAmount,
            idempotencyKey,
            recordedByUserId,
            Timestamp.from(now)
        );
    }

    private static String normalizeMethod(String method) {
        if (method == null || method.isBlank()) {
            return "CASH";
        }
        String upper = method.trim().toUpperCase(Locale.ROOT);
        return "BANK_TRANSFER".equals(upper) ? "BANK_TRANSFER" : "CASH";
    }
}
