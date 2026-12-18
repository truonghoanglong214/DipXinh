-- =====================================================
-- DipXinh V16 - Rental Unit-Level Tracking & Order Assignments
-- =====================================================

-- 1. Track which physical rental_unit(s) are assigned to each rental order
CREATE TABLE rental_order_unit_assignments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    order_item_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    assigned_at timestamptz NOT NULL DEFAULT now(),
    assigned_by uuid REFERENCES app_users(id),
    released_at timestamptz,
    return_condition varchar(32)
        CHECK (
            return_condition IS NULL OR return_condition IN (
                'READY',
                'CLEANING',
                'ALTERATION',
                'MAINTENANCE',
                'OUT_OF_SERVICE'
            )
        ),
    notes text,

    FOREIGN KEY (shop_id, order_id)
        REFERENCES rental_orders(shop_id, id),
    FOREIGN KEY (shop_id, rental_unit_id)
        REFERENCES rental_units(shop_id, id)
);

-- Prevent a single physical unit from being actively assigned to two orders simultaneously
CREATE UNIQUE INDEX ux_active_unit_assignment
    ON rental_order_unit_assignments(shop_id, rental_unit_id)
    WHERE released_at IS NULL;

CREATE INDEX ix_unit_assignments_shop_order
    ON rental_order_unit_assignments(shop_id, order_id);

CREATE INDEX ix_rental_units_shop_variant_active
    ON rental_units(shop_id, variant_id)
    WHERE is_retired = false;

-- 2. Backfill physical rental_units from existing rental_stock rows (idempotent)
DO $$
DECLARE
    rec RECORD;
    existing_total integer;
    existing_maint integer;
    seq_num integer;
    candidate_code varchar(90);
    target_condition varchar(32);
    i integer;
BEGIN
    FOR rec IN
        SELECT rs.shop_id, rs.variant_id, rs.quantity_total, rs.quantity_maintenance, pv.variant_sku
        FROM rental_stock rs
        JOIN product_variants pv
          ON pv.shop_id = rs.shop_id AND pv.id = rs.variant_id
        WHERE rs.quantity_total > 0
    LOOP
        SELECT COUNT(*) INTO existing_total
        FROM rental_units ru
        WHERE ru.shop_id = rec.shop_id
          AND ru.variant_id = rec.variant_id
          AND ru.is_retired = false;

        SELECT COUNT(*) INTO existing_maint
        FROM rental_units ru
        WHERE ru.shop_id = rec.shop_id
          AND ru.variant_id = rec.variant_id
          AND ru.is_retired = false
          AND ru.physical_condition IN ('MAINTENANCE', 'ALTERATION', 'OUT_OF_SERVICE');

        IF existing_total < rec.quantity_total THEN
            seq_num := existing_total;
            FOR i IN 1..(rec.quantity_total - existing_total) LOOP
                LOOP
                    seq_num := seq_num + 1;
                    candidate_code := left(rec.variant_sku, 80) || '-' || lpad(seq_num::text, 2, '0');
                    EXIT WHEN NOT EXISTS (
                        SELECT 1 FROM rental_units ru
                        WHERE ru.shop_id = rec.shop_id AND ru.unit_code = candidate_code
                    );
                END LOOP;

                IF existing_maint < rec.quantity_maintenance THEN
                    target_condition := 'MAINTENANCE';
                    existing_maint := existing_maint + 1;
                ELSE
                    target_condition := 'READY';
                END IF;

                INSERT INTO rental_units (
                    shop_id,
                    variant_id,
                    qr_token,
                    unit_code,
                    physical_condition
                ) VALUES (
                    rec.shop_id,
                    rec.variant_id,
                    'DXU-' || replace(gen_random_uuid()::text, '-', ''),
                    candidate_code,
                    target_condition
                );
            END LOOP;
        END IF;
    END LOOP;
END $$;
