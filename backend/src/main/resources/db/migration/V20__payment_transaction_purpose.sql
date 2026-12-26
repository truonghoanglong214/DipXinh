-- V20: Explicit purpose column on payment_transactions to decouple ledger/reporting from idempotency_key suffixes

ALTER TABLE payment_transactions
    ADD COLUMN purpose varchar(32);

UPDATE payment_transactions
SET purpose = CASE
    WHEN idempotency_key LIKE '%:ADVANCE' THEN 'ADVANCE'
    WHEN idempotency_key LIKE '%:RENTAL_BALANCE' THEN 'RENTAL_BALANCE'
    WHEN idempotency_key LIKE '%:SECURITY_DEPOSIT' THEN 'SECURITY_DEPOSIT'
    WHEN idempotency_key LIKE '%:DEP_REFUND_TX' THEN 'DEPOSIT_REFUND'
    WHEN idempotency_key LIKE '%:EXTRA_CHARGE' THEN 'EXTRA_CHARGE'
    WHEN idempotency_key LIKE '%:ADVANCE_REFUND' THEN 'ADVANCE_REFUND'
    WHEN idempotency_key LIKE '%:DEBT_COLLECTION' THEN 'DEBT_COLLECTION'
    WHEN kind = 'REFUND' THEN 'ADVANCE_REFUND'
    ELSE 'RENTAL_BALANCE'
END
WHERE purpose IS NULL;

ALTER TABLE payment_transactions
    ALTER COLUMN purpose SET NOT NULL;

ALTER TABLE payment_transactions
    ADD CONSTRAINT ck_payment_transactions_purpose
        CHECK (purpose IN (
            'ADVANCE',
            'RENTAL_BALANCE',
            'SECURITY_DEPOSIT',
            'DEPOSIT_REFUND',
            'EXTRA_CHARGE',
            'ADVANCE_REFUND',
            'DEBT_COLLECTION'
        ));

CREATE INDEX IF NOT EXISTS ix_payment_transactions_shop_purpose_status_created
    ON payment_transactions (shop_id, purpose, status, created_at);
