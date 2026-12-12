-- =====================================================
-- DipXinh V12 - Lean Rental Order Lifecycle & 1-Step Deposit Settlement
-- =====================================================

-- 1. Index customer_profiles by shop + phone for fast Walk-in POS lookup
CREATE INDEX IF NOT EXISTS ix_customer_profiles_shop_phone
    ON customer_profiles(shop_id, contact_phone)
    WHERE contact_phone IS NOT NULL;

-- 2. Extend rental_orders for Lean No-QR lifecycle
ALTER TABLE rental_orders
    ADD COLUMN channel varchar(24) NOT NULL DEFAULT 'STOREFRONT'
        CHECK (channel IN ('STOREFRONT', 'IN_STORE_POS')),
    ADD COLUMN hold_stage varchar(32) NOT NULL DEFAULT 'AWAITING_TRANSFER'
        CHECK (hold_stage IN ('AWAITING_TRANSFER', 'AWAITING_VERIFICATION', 'CONFIRMED', 'RELEASED')),
    ADD COLUMN hold_expires_at timestamptz,
    ADD COLUMN transfer_reported_at timestamptz,
    ADD COLUMN transfer_proof_ref varchar(160),
    ADD COLUMN block_end_at timestamptz,
    ADD COLUMN delivery_address text,
    ADD COLUMN delivery_fee numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (delivery_fee >= 0),
    ADD COLUMN alteration_note text,
    ADD COLUMN accessories_checklist jsonb NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN advance_required numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (advance_required >= 0),
    ADD COLUMN advance_paid numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (advance_paid >= 0),
    ADD COLUMN rental_paid numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (rental_paid >= 0),
    ADD COLUMN deposit_required numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (deposit_required >= 0),
    ADD COLUMN deposit_collected numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (deposit_collected >= 0),
    ADD COLUMN late_fee numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (late_fee >= 0),
    ADD COLUMN damage_fee numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (damage_fee >= 0),
    ADD COLUMN deposit_refunded numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (deposit_refunded >= 0),
    ADD COLUMN extra_charge_collected numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (extra_charge_collected >= 0),
    ADD COLUMN settlement_note text,
    ADD COLUMN handed_over_at timestamptz,
    ADD COLUMN handed_over_by uuid REFERENCES app_users(id),
    ADD COLUMN returned_at timestamptz,
    ADD COLUMN settled_at timestamptz,
    ADD COLUMN settled_by uuid REFERENCES app_users(id),
    ADD COLUMN cancelled_at timestamptz,
    ADD COLUMN cancel_reason text,
    ADD COLUMN buffer_released_at timestamptz;

CREATE INDEX ix_rental_orders_shop_status_pickup
    ON rental_orders(shop_id, status, pickup_at);

CREATE INDEX ix_rental_orders_hold_expires
    ON rental_orders(shop_id, hold_expires_at)
    WHERE status = 'PENDING_PAYMENT' AND hold_stage = 'AWAITING_TRANSFER';

-- 3. Extend rental_order_items with explicit variant/pricing snapshots
ALTER TABLE rental_order_items
    ADD COLUMN product_id uuid,
    ADD COLUMN product_title varchar(220),
    ADD COLUMN variant_sku varchar(90),
    ADD COLUMN size_label varchar(40),
    ADD COLUMN color_label varchar(80),
    ADD COLUMN rental_base_price numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (rental_base_price >= 0),
    ADD COLUMN rental_base_days integer NOT NULL DEFAULT 1
        CHECK (rental_base_days >= 1),
    ADD COLUMN rental_extra_day_price numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (rental_extra_day_price >= 0),
    ADD COLUMN deposit_per_unit numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (deposit_per_unit >= 0),
    ADD COLUMN line_rental_total numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (line_rental_total >= 0),
    ADD COLUMN line_deposit_total numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (line_deposit_total >= 0);

-- 4. Idempotency guard for rental booking & settlement actions
CREATE TABLE order_idempotency_keys (
    shop_id uuid NOT NULL REFERENCES shops(id),
    idempotency_key varchar(120) NOT NULL,
    operation varchar(40) NOT NULL,
    order_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),

    PRIMARY KEY (shop_id, operation, idempotency_key),

    FOREIGN KEY (shop_id, order_id)
        REFERENCES rental_orders(shop_id, id)
);
