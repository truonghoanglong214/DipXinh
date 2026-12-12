-- =====================================================
-- DipXinh V13 - Lean Sales Orders & Notifications Index
-- =====================================================

-- 1. Lean sales orders (Storefront 30m hold + Walk-in POS)
CREATE TABLE sale_orders (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_id uuid NOT NULL,
    public_code varchar(60) NOT NULL,

    channel varchar(24) NOT NULL DEFAULT 'STOREFRONT'
        CHECK (channel IN ('STOREFRONT', 'IN_STORE_POS')),

    status varchar(32) NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'COMPLETED', 'CANCELLED', 'EXPIRED')),

    pickup_method varchar(24) NOT NULL DEFAULT 'IN_STORE'
        CHECK (pickup_method IN ('IN_STORE', 'LOCAL_DELIVERY')),

    delivery_address text,
    customer_note text,

    subtotal_amount numeric(14, 2) NOT NULL DEFAULT 0 CHECK (subtotal_amount >= 0),
    shipping_fee numeric(14, 2) NOT NULL DEFAULT 0 CHECK (shipping_fee >= 0),
    total_amount numeric(14, 2) NOT NULL DEFAULT 0 CHECK (total_amount >= 0),
    paid_amount numeric(14, 2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),

    payment_method varchar(24) NOT NULL DEFAULT 'BANK_TRANSFER'
        CHECK (payment_method IN ('CASH', 'BANK_TRANSFER')),

    hold_expires_at timestamptz,
    transfer_reported_at timestamptz,
    transfer_proof_ref varchar(160),

    paid_at timestamptz,
    paid_verified_by uuid REFERENCES app_users(id),
    completed_at timestamptz,
    completed_by uuid REFERENCES app_users(id),
    cancelled_at timestamptz,
    cancel_reason text,
    created_by uuid REFERENCES app_users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0,

    UNIQUE (shop_id, id),
    UNIQUE (shop_id, public_code),

    FOREIGN KEY (shop_id, customer_id)
        REFERENCES customer_profiles(shop_id, id)
);

CREATE INDEX ix_sale_orders_shop_status_created
    ON sale_orders(shop_id, status, created_at DESC);

CREATE INDEX ix_sale_orders_hold_expires
    ON sale_orders(hold_expires_at)
    WHERE status = 'PENDING_PAYMENT'
      AND hold_expires_at IS NOT NULL
      AND transfer_reported_at IS NULL;

-- 2. Sale order line items with variant/price snapshot
CREATE TABLE sale_order_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    product_id uuid NOT NULL,
    product_title varchar(220) NOT NULL,
    variant_sku varchar(90),
    size_label varchar(40),
    color_label varchar(80),
    quantity integer NOT NULL CHECK (quantity >= 1),
    unit_sale_price numeric(14, 2) NOT NULL CHECK (unit_sale_price >= 0),
    line_total numeric(14, 2) NOT NULL CHECK (line_total >= 0),

    FOREIGN KEY (shop_id, order_id)
        REFERENCES sale_orders(shop_id, id)
        ON DELETE CASCADE,

    FOREIGN KEY (shop_id, variant_id)
        REFERENCES product_variants(shop_id, id)
);

CREATE INDEX ix_sale_order_items_order
    ON sale_order_items(shop_id, order_id);

-- 3. Idempotency guard for storefront checkout & POS sale actions
CREATE TABLE sale_idempotency_keys (
    shop_id uuid NOT NULL REFERENCES shops(id),
    idempotency_key varchar(120) NOT NULL,
    operation varchar(40) NOT NULL,
    order_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),

    PRIMARY KEY (shop_id, operation, idempotency_key),

    FOREIGN KEY (shop_id, order_id)
        REFERENCES sale_orders(shop_id, id)
);

-- 4. Index for fast in-app notification bell lookup per shop staff user
CREATE INDEX IF NOT EXISTS ix_notifications_shop_recipient_created
    ON notifications(shop_id, recipient_user_id, created_at DESC);
