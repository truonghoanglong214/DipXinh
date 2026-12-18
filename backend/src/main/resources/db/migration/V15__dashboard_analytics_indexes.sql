-- =====================================================
-- DipXinh V15 - Analytics & Outbox Covering Indexes
-- =====================================================

-- 1. Payment transactions by shop, status, and created_at (cashflow & analytics)
CREATE INDEX IF NOT EXISTS ix_payment_tx_shop_status_created
    ON payment_transactions(shop_id, status, created_at DESC);

-- 2. Settled rental orders by shop and settled_at
CREATE INDEX IF NOT EXISTS ix_rental_orders_shop_settled_at
    ON rental_orders(shop_id, settled_at DESC)
    WHERE settled_at IS NOT NULL;

-- 3. Rental orders by created_at (platform-wide GMV & order trends)
CREATE INDEX IF NOT EXISTS ix_rental_orders_created_at
    ON rental_orders(created_at DESC);

-- 4. Paid sale orders by shop and paid_at
CREATE INDEX IF NOT EXISTS ix_sale_orders_shop_paid_at
    ON sale_orders(shop_id, paid_at DESC)
    WHERE paid_at IS NOT NULL;

-- 5. Outbox events by created_at (platform system health)
CREATE INDEX IF NOT EXISTS ix_outbox_events_created_at
    ON outbox_events(created_at DESC);

-- 6. Audit logs by occurred_at (platform audit trail)
CREATE INDEX IF NOT EXISTS ix_audit_logs_occurred_at
    ON audit_logs(occurred_at DESC);
