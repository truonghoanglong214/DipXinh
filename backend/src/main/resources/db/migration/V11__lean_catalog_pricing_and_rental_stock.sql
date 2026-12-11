-- =====================================================
-- DipXinh V11 - Lean Catalog Direct Pricing & Rental Stock (No QR)
-- =====================================================

-- 1. Extend products with included accessories checklist & media images
ALTER TABLE products
    ADD COLUMN included_accessories jsonb NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN images jsonb NOT NULL DEFAULT '[]'::jsonb;

-- 2. Direct rental & sale pricing on product_variants
ALTER TABLE product_variants
    ADD COLUMN rental_base_price numeric(14, 2)
        CHECK (rental_base_price IS NULL OR rental_base_price >= 0),
    ADD COLUMN rental_base_days integer NOT NULL DEFAULT 1
        CHECK (rental_base_days >= 1),
    ADD COLUMN rental_extra_day_price numeric(14, 2)
        CHECK (rental_extra_day_price IS NULL OR rental_extra_day_price >= 0),
    ADD COLUMN security_deposit_amount numeric(14, 2) NOT NULL DEFAULT 0
        CHECK (security_deposit_amount >= 0),
    ADD COLUMN sale_price numeric(14, 2)
        CHECK (sale_price IS NULL OR sale_price >= 0),
    ADD COLUMN compare_at_sale_price numeric(14, 2)
        CHECK (compare_at_sale_price IS NULL OR compare_at_sale_price >= 0);

-- 3. Quantity-based rental inventory (replaces physical QR RentalUnit model)
CREATE TABLE rental_stock (
    shop_id uuid NOT NULL,
    variant_id uuid NOT NULL,

    quantity_total integer NOT NULL DEFAULT 0
        CHECK (quantity_total >= 0),

    quantity_maintenance integer NOT NULL DEFAULT 0
        CHECK (quantity_maintenance >= 0),

    version bigint NOT NULL DEFAULT 0,

    PRIMARY KEY (shop_id, variant_id),

    FOREIGN KEY (shop_id, variant_id)
        REFERENCES product_variants(shop_id, id),

    CHECK (quantity_maintenance <= quantity_total)
);
