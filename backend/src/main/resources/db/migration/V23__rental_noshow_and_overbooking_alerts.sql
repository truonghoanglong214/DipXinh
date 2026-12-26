-- V23: Confirmed rental no-show monitoring and pickup no-show threshold settings

ALTER TABLE shop_settings
    ADD COLUMN pickup_no_show_hours integer NOT NULL DEFAULT 6
        CHECK (pickup_no_show_hours BETWEEN 1 AND 72);

ALTER TABLE rental_orders
    ADD COLUMN no_show_notified_at timestamptz;

CREATE INDEX IF NOT EXISTS ix_rental_orders_confirmed_pickup_noshow
    ON rental_orders (shop_id, pickup_at)
    WHERE status = 'CONFIRMED' AND no_show_notified_at IS NULL;
