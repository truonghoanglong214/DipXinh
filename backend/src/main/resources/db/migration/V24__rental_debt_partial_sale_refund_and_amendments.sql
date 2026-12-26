-- V24: Rental debt settlement (extra_charge_due), partial sale refunds, and sale return window setting

ALTER TABLE rental_orders
    ADD COLUMN extra_charge_due numeric(14,2) NOT NULL DEFAULT 0
        CHECK (extra_charge_due >= 0);

ALTER TABLE sale_order_items
    ADD COLUMN refunded_quantity integer NOT NULL DEFAULT 0
        CHECK (refunded_quantity >= 0 AND refunded_quantity <= quantity);

ALTER TABLE shop_settings
    ADD COLUMN sale_return_window_days integer NOT NULL DEFAULT 7
        CHECK (sale_return_window_days BETWEEN 0 AND 90);
