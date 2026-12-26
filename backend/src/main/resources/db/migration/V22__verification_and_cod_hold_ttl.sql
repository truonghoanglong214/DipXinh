-- V22: TTL for transfer verification holds and COD confirmation holds to prevent permanent inventory locking

ALTER TABLE shop_settings
    ADD COLUMN verification_hold_hours integer NOT NULL DEFAULT 12
        CHECK (verification_hold_hours BETWEEN 1 AND 72),
    ADD COLUMN cod_confirmation_hours integer NOT NULL DEFAULT 24
        CHECK (cod_confirmation_hours BETWEEN 1 AND 168);

ALTER TABLE rental_orders
    ADD COLUMN verification_expires_at timestamptz;

UPDATE rental_orders
SET verification_expires_at = LEAST(
    COALESCE(transfer_reported_at, created_at) + interval '12 hours',
    pickup_at
)
WHERE status = 'PENDING_PAYMENT'
  AND hold_stage = 'AWAITING_VERIFICATION'
  AND verification_expires_at IS NULL;

CREATE INDEX IF NOT EXISTS ix_rental_orders_verification_expires
    ON rental_orders (shop_id, verification_expires_at)
    WHERE status = 'PENDING_PAYMENT' AND hold_stage = 'AWAITING_VERIFICATION';

ALTER TABLE sale_orders
    ADD COLUMN cod_confirmed_at timestamptz,
    ADD COLUMN cod_confirmed_by uuid REFERENCES app_users(id);
