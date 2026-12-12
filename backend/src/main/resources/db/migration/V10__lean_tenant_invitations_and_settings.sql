-- =====================================================
-- DipXinh V10 - Lean Tenant Invitations, Settings & Plans
-- =====================================================

-- 1. Pending email invitations (V3 shop_memberships requires user_id NOT NULL)
CREATE TABLE shop_invitations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    email varchar(320) NOT NULL,
    role_code varchar(40) NOT NULL
        CHECK (role_code IN ('MANAGER', 'STAFF')),
    token_hash char(64) NOT NULL UNIQUE
        CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    status varchar(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    invited_by uuid NOT NULL REFERENCES app_users(id),
    expires_at timestamptz NOT NULL,
    accepted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),

    CHECK (expires_at > created_at)
);

CREATE INDEX idx_shop_invitations_shop_status
    ON shop_invitations(shop_id, status);

CREATE INDEX idx_shop_invitations_email_pending
    ON shop_invitations(lower(email))
    WHERE status = 'PENDING';

-- 2. Extend shop_settings for Lean MVP operations
ALTER TABLE shop_settings
    ADD COLUMN business_hours jsonb NOT NULL DEFAULT '{"open":"09:00","close":"21:00"}'::jsonb,
    ADD COLUMN bank_account_info jsonb NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN post_return_buffer_hours integer NOT NULL DEFAULT 24
        CHECK (post_return_buffer_hours BETWEEN 0 AND 168),
    ADD COLUMN late_return_grace_minutes integer NOT NULL DEFAULT 60
        CHECK (late_return_grace_minutes BETWEEN 0 AND 720),
    ADD COLUMN shipping_fee numeric(14,2) NOT NULL DEFAULT 0
        CHECK (shipping_fee >= 0),
    ADD COLUMN free_shipping_threshold numeric(14,2)
        CHECK (free_shipping_threshold IS NULL OR free_shipping_threshold >= 0);

-- 3. Update fitting_policies defaults (30-min slots, 2 customers/slot)
ALTER TABLE fitting_policies
    ALTER COLUMN slot_minutes SET DEFAULT 30,
    ALTER COLUMN capacity SET DEFAULT 2;

-- 4. Add product_limit to saas_plans & seed default Lean plans
ALTER TABLE saas_plans
    ADD COLUMN product_limit integer NOT NULL DEFAULT 100
        CHECK (product_limit >= 0);

INSERT INTO saas_plans (code, name, staff_limit, rental_unit_limit, product_limit, ai_quota_limit, price_per_month, is_active)
VALUES
    ('TRIAL', 'Gói Dùng Thử', 5, 0, 50, 0, 0, true),
    ('PRO', 'Gói Chuyên Nghiệp', 20, 0, 500, 0, 499000, true)
ON CONFLICT (code) DO NOTHING;
