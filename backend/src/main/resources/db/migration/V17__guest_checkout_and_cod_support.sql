-- =====================================================
-- DipXinh V17 - Guest Checkout Tracking, Phone Normalization & COD
-- =====================================================

-- 1. Public order tracking token hash (SHA-256 hex) for guest & email quick links
ALTER TABLE rental_orders
    ADD COLUMN tracking_token_hash char(64);

ALTER TABLE sale_orders
    ADD COLUMN tracking_token_hash char(64);

CREATE INDEX ix_rental_orders_shop_public_code
    ON rental_orders(shop_id, public_code);

CREATE INDEX ix_sale_orders_shop_public_code
    ON sale_orders(shop_id, public_code);

-- 2. Expand sale_orders.payment_method to allow COD
DO $$
DECLARE
    con_name text;
BEGIN
    SELECT c.conname INTO con_name
    FROM pg_constraint c
    JOIN pg_class t ON t.oid = c.conrelid
    WHERE t.relname = 'sale_orders'
      AND c.contype = 'c'
      AND pg_get_constraintdef(c.oid) LIKE '%payment_method%';

    IF con_name IS NOT NULL THEN
        EXECUTE format('ALTER TABLE sale_orders DROP CONSTRAINT %I', con_name);
    END IF;
END $$;

ALTER TABLE sale_orders
    ADD CONSTRAINT sale_orders_payment_method_check
    CHECK (payment_method IN ('CASH', 'BANK_TRANSFER', 'COD'));

-- 3. Normalized phone on customer_profiles for deduplication & guest-to-user linking
ALTER TABLE customer_profiles
    ADD COLUMN normalized_phone varchar(32);

UPDATE customer_profiles
SET normalized_phone = CASE
    WHEN contact_phone IS NULL OR btrim(contact_phone) = '' THEN NULL
    ELSE regexp_replace(
        regexp_replace(
            regexp_replace(btrim(contact_phone), '[^0-9+]', '', 'g'),
            '^\+84',
            '0'
        ),
        '^84([0-9]{9,10})$',
        '0\1'
    )
END;

CREATE INDEX ix_customer_profiles_shop_norm_phone
    ON customer_profiles(shop_id, normalized_phone)
    WHERE normalized_phone IS NOT NULL;
