-- V18: Sale refunds accounting, product soft-archive, CRM metadata & overdue rental notification tracking

ALTER TABLE sale_orders
    ADD COLUMN refunded_amount numeric(14,2) NOT NULL DEFAULT 0 CHECK (refunded_amount >= 0),
    ADD COLUMN refunded_at timestamptz,
    ADD COLUMN refund_method varchar(24) CHECK (refund_method IS NULL OR refund_method IN ('CASH', 'BANK_TRANSFER'));

CREATE INDEX IF NOT EXISTS ix_sale_orders_shop_refunded_at
    ON sale_orders(shop_id, refunded_at)
    WHERE refunded_at IS NOT NULL;

ALTER TABLE products
    ADD COLUMN archived_at timestamptz;

ALTER TABLE customer_profiles
    ADD COLUMN crm_notes text,
    ADD COLUMN risk_flag varchar(24) NOT NULL DEFAULT 'NONE' CHECK (risk_flag IN ('NONE', 'VIP', 'WATCHLIST', 'BLACKLIST')),
    ADD COLUMN created_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE rental_orders
    ADD COLUMN overdue_notified_at timestamptz;
