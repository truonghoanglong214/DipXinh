-- DIPXINH / DỊPXINH: PostgreSQL schema starter (architecture reference, not production-complete)
-- OVERRIDE 2026-12-06 (LEAN NO-QR MVP): Project switched to Quantity-based Rental Stock (`rental_stock` per variant),
-- 1-step deposit settlement on `rental_orders`, empty-slot Fitting Appointments (`V6`), basic Sales, and 3 fixed roles.
-- Do NOT modify applied V1–V9; follow `V10..V13` in `Codex-plans/DipXinh_Phased_BE_FE_Implementation_Plan.md`.
-- Revision 1.1 | 2026-10-11 (authentication sessions / rotating refresh tokens)
-- Updated 2026-11-06 (Addendum v1.2: P2 A02 AI Discovery) & 2026-12-04 (Addendum v1.3: Core Business Alignments 1A–8A via V10+)
-- IMPORTANT: Flyway V1–V9 derived from lines 5–609 are ALREADY APPLIED and MUST NOT be edited retroactively; see Addendum v1.3 for V10+ forward-only DDL.
-- Run in an empty dedicated PostgreSQL database. Review all policies / migrations before production use.
-- Tenant-scoped rows carry shop_id; cross-tenant FK integrity is reinforced by (shop_id,id) foreign keys.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 01. Platform identity / tenancy
CREATE TABLE app_users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email varchar(320) NOT NULL UNIQUE,
    password_hash text NOT NULL,
    display_name varchar(160),
    status varchar(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LOCKED','DISABLED')),
    created_at timestamptz NOT NULL DEFAULT now()
);
-- 01A. Auth sessions and rotating refresh tokens (global user identity; NOT tenant-owned)
-- Access token: short-lived signed JWT (example TTL 15 minutes), NOT stored here.
-- Refresh token: cryptographically random opaque secret (>= 256 bits), returned in HttpOnly/Secure cookie.
-- NEVER store raw refresh tokens: store SHA-256 of high-entropy token bytes (hex) only.
-- Cookie on same-origin reverse proxy: host-only, Path=/v1/auth, HttpOnly, Secure, SameSite=Lax.
-- POST refresh/logout must additionally enforce trusted Origin and CSRF protections.
CREATE TABLE auth_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES app_users(id),
    client_label varchar(120),
    created_at timestamptz NOT NULL DEFAULT now(),
    last_used_at timestamptz NOT NULL DEFAULT now(),
    absolute_expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    revocation_reason varchar(60),
    CHECK (absolute_expires_at > created_at),
    CHECK (revoked_at IS NULL OR revocation_reason IS NOT NULL),
    UNIQUE (id, user_id)
);
CREATE INDEX idx_auth_sessions_user_active
    ON auth_sessions(user_id, absolute_expires_at)
    WHERE revoked_at IS NULL;

CREATE TABLE auth_refresh_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id uuid NOT NULL REFERENCES auth_sessions(id) ON DELETE CASCADE,
    token_hash char(64) NOT NULL UNIQUE,
    parent_token_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    revoked_at timestamptz,
    reuse_detected_at timestamptz,
    CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CHECK (expires_at > created_at),
    UNIQUE(session_id, id),
    UNIQUE(parent_token_id),
    FOREIGN KEY (session_id, parent_token_id)
        REFERENCES auth_refresh_tokens(session_id, id)
);
-- At most one currently usable token per login session (expired tokens must be marked revoked/used before reissuing).
CREATE UNIQUE INDEX ux_one_live_refresh_token_per_session
    ON auth_refresh_tokens(session_id)
    WHERE used_at IS NULL AND revoked_at IS NULL;
CREATE INDEX idx_auth_refresh_tokens_session_created
    ON auth_refresh_tokens(session_id, created_at DESC);
CREATE INDEX idx_auth_refresh_tokens_expiration
    ON auth_refresh_tokens(expires_at)
    WHERE used_at IS NULL AND revoked_at IS NULL;

CREATE TABLE shops (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slug varchar(90) NOT NULL UNIQUE,
    name varchar(200) NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','RESTRICTED','SUSPENDED')),
    owner_user_id uuid NOT NULL REFERENCES app_users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT shop_slug_format CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);
CREATE TABLE shop_roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    code varchar(40) NOT NULL,
    display_name varchar(120) NOT NULL,
    UNIQUE(shop_id, id), UNIQUE(shop_id, code)
);
CREATE TABLE shop_memberships (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    user_id uuid NOT NULL REFERENCES app_users(id),
    role_id uuid NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('INVITED','ACTIVE','DISABLED')),
    joined_at timestamptz,
    UNIQUE(shop_id,id), UNIQUE(shop_id,user_id),
    FOREIGN KEY (shop_id,role_id) REFERENCES shop_roles(shop_id,id)
);
CREATE TABLE role_permissions (
    role_id uuid NOT NULL REFERENCES shop_roles(id),
    permission_code varchar(80) NOT NULL,
    PRIMARY KEY(role_id,permission_code)
);
CREATE TABLE shop_settings (
    shop_id uuid PRIMARY KEY REFERENCES shops(id),
    currency char(3) NOT NULL DEFAULT 'VND',
    time_zone varchar(60) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
    store_enabled boolean NOT NULL DEFAULT true,
    storefront_theme jsonb NOT NULL DEFAULT '{}'::jsonb
);

-- 02. Catalog and physical rental inventory
CREATE TABLE categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    parent_id uuid,
    name varchar(160) NOT NULL,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,parent_id) REFERENCES categories(shop_id,id)
);
CREATE TABLE products (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    category_id uuid,
    sku varchar(80) NOT NULL,
    title varchar(220) NOT NULL,
    description text,
    supports_rental boolean NOT NULL DEFAULT true,
    supports_sale boolean NOT NULL DEFAULT false,
    is_published boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id), UNIQUE(shop_id,sku),
    FOREIGN KEY(shop_id,category_id) REFERENCES categories(shop_id,id),
    CHECK (supports_rental OR supports_sale)
);
CREATE TABLE product_variants (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    product_id uuid NOT NULL,
    variant_sku varchar(90) NOT NULL,
    size_label varchar(40),
    color_label varchar(80),
    garment_measurements jsonb NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE(shop_id,id), UNIQUE(shop_id,variant_sku),
    FOREIGN KEY(shop_id,product_id) REFERENCES products(shop_id,id)
);
CREATE TABLE rental_units (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    qr_token varchar(120) NOT NULL UNIQUE,
    unit_code varchar(90) NOT NULL,
    physical_condition varchar(32) NOT NULL DEFAULT 'READY'
      CHECK(physical_condition IN ('READY','OUT','CLEANING','ALTERATION','MAINTENANCE','OUT_OF_SERVICE')),
    current_measurements jsonb NOT NULL DEFAULT '{}'::jsonb,
    actual_ready_at timestamptz,
    is_retired boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE(shop_id,id), UNIQUE(shop_id,unit_code),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id)
);
CREATE TABLE sale_stock (
    shop_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    quantity_on_hand integer NOT NULL DEFAULT 0 CHECK(quantity_on_hand >= 0),
    quantity_reserved integer NOT NULL DEFAULT 0 CHECK(quantity_reserved >= 0),
    version bigint NOT NULL DEFAULT 0,
    PRIMARY KEY(shop_id,variant_id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id),
    CHECK (quantity_reserved <= quantity_on_hand)
);
CREATE TABLE inventory_movements (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    rental_unit_id uuid,
    variant_id uuid,
    movement_type varchar(48) NOT NULL,
    quantity_delta integer,
    reason text,
    actor_user_id uuid REFERENCES app_users(id),
    recorded_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id),
    CHECK(rental_unit_id IS NOT NULL OR variant_id IS NOT NULL)
);
CREATE TABLE garment_bundles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    code varchar(80) NOT NULL,
    name varchar(160) NOT NULL,
    UNIQUE(shop_id,id), UNIQUE(shop_id,code)
);
CREATE TABLE bundle_components (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    bundle_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    is_optional boolean NOT NULL DEFAULT false,
    quantity integer NOT NULL DEFAULT 1 CHECK(quantity > 0),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,bundle_id) REFERENCES garment_bundles(shop_id,id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id)
);

-- 03. Customer relationships, pricing and booking
CREATE TABLE customer_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    user_id uuid REFERENCES app_users(id),
    contact_name varchar(160) NOT NULL,
    contact_email varchar(320),
    contact_phone varchar(40),
    measurements jsonb NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE(shop_id,id), UNIQUE(shop_id,user_id)
);
CREATE TABLE rental_price_policies (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    name varchar(120) NOT NULL,
    rules jsonb NOT NULL,
    version integer NOT NULL DEFAULT 1,
    active boolean NOT NULL DEFAULT true,
    UNIQUE(shop_id,id)
);
CREATE TABLE rental_orders (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_id uuid NOT NULL,
    public_code varchar(60) NOT NULL,
    status varchar(40) NOT NULL DEFAULT 'PENDING_REVIEW'
      CHECK(status IN ('PENDING_REVIEW','PENDING_PAYMENT','CONFIRMED','IN_PROGRESS',
                       'PARTIALLY_RETURNED','SETTLEMENT_PENDING','COMPLETED','CANCELLED','EXPIRED')),
    event_at timestamptz,
    pickup_at timestamptz NOT NULL,
    return_due_at timestamptz NOT NULL,
    pickup_method varchar(24) NOT NULL DEFAULT 'IN_STORE' CHECK(pickup_method IN ('IN_STORE','LOCAL_DELIVERY')),
    return_method varchar(24) NOT NULL DEFAULT 'IN_STORE' CHECK(return_method IN ('IN_STORE','LOCAL_COLLECTION')),
    rental_amount numeric(14,2) NOT NULL DEFAULT 0 CHECK(rental_amount >= 0),
    services_amount numeric(14,2) NOT NULL DEFAULT 0 CHECK(services_amount >= 0),
    currency char(3) NOT NULL DEFAULT 'VND',
    cancellation_policy_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
    price_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamptz NOT NULL DEFAULT now(),
    confirmed_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE(shop_id,id), UNIQUE(shop_id,public_code),
    FOREIGN KEY(shop_id,customer_id) REFERENCES customer_profiles(shop_id,id),
    CHECK(pickup_at < return_due_at)
);
CREATE TABLE rental_order_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    bundle_id uuid,
    quantity integer NOT NULL CHECK(quantity > 0),
    agreed_unit_price numeric(14,2) NOT NULL CHECK(agreed_unit_price >= 0),
    snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id),
    FOREIGN KEY(shop_id,bundle_id) REFERENCES garment_bundles(shop_id,id)
);
CREATE TABLE reservation_holds (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'ACTIVE'
      CHECK(status IN ('ACTIVE','CONFIRMED','EXPIRED','CANCELLED')),
    expires_at timestamptz NOT NULL,
    extension_count integer NOT NULL DEFAULT 0 CHECK(extension_count >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id)
);
CREATE TABLE rental_allocations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    item_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    hold_id uuid,
    start_at timestamptz NOT NULL,
    end_at timestamptz NOT NULL,
    block_start_at timestamptz NOT NULL,
    block_end_at timestamptz NOT NULL,
    booked_window tstzrange GENERATED ALWAYS AS (tstzrange(block_start_at,block_end_at,'[)')) STORED,
    status varchar(24) NOT NULL CHECK(status IN ('HELD','CONFIRMED','RELEASED','CANCELLED','EXPIRED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,item_id) REFERENCES rental_order_items(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id),
    FOREIGN KEY(shop_id,hold_id) REFERENCES reservation_holds(shop_id,id),
    CHECK(start_at < end_at), CHECK(block_start_at <= start_at), CHECK(end_at <= block_end_at),
    CHECK(block_start_at < block_end_at),
    CONSTRAINT no_same_unit_overlapping_active_bookings EXCLUDE USING gist (
      shop_id WITH =, rental_unit_id WITH =, booked_window WITH &&
    ) WHERE (status IN ('HELD','CONFIRMED'))
);
CREATE INDEX ix_rental_allocations_order ON rental_allocations(shop_id,order_id,status);
CREATE INDEX ix_rental_holds_due ON reservation_holds(expires_at) WHERE status='ACTIVE';

-- This table intentionally permits overlap with already-confirmed allocations:
-- unexpected damage/late repair must be recordable, then flagged as an operational conflict.
CREATE TABLE unit_unavailability (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    reason varchar(40) NOT NULL CHECK(reason IN ('CLEANING','ALTERATION','MAINTENANCE','DAMAGE','OTHER')),
    expected_ready_at timestamptz,
    actual_ready_at timestamptz,
    blocked_from timestamptz NOT NULL,
    blocked_until timestamptz,
    status varchar(24) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','RELEASED','CANCELLED')),
    note text,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id)
);
CREATE INDEX ix_unit_unavailability_open ON unit_unavailability(shop_id,rental_unit_id,status);
CREATE TABLE operational_conflicts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    unavailability_id uuid,
    status varchar(30) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','IN_REVIEW','RESOLVED')),
    description text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id),
    FOREIGN KEY(shop_id,unavailability_id) REFERENCES unit_unavailability(shop_id,id)
);
CREATE TABLE order_amendments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    type varchar(40) NOT NULL,
    before_state jsonb NOT NULL,
    after_state jsonb NOT NULL,
    reason text,
    actor_user_id uuid NOT NULL REFERENCES app_users(id),
    approved_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id)
);
CREATE TABLE waitlist_entries (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    wanted_pickup_at timestamptz NOT NULL,
    wanted_return_due_at timestamptz NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'WAITING' CHECK(status IN ('WAITING','NOTIFIED','CONVERTED','CANCELLED','EXPIRED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,customer_id) REFERENCES customer_profiles(shop_id,id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id),
    CHECK(wanted_pickup_at < wanted_return_due_at)
);

-- 04. Operations: fitting, alterations, fulfillment, returns
CREATE TABLE fitting_policies (
    shop_id uuid PRIMARY KEY REFERENCES shops(id),
    slot_minutes integer NOT NULL DEFAULT 60 CHECK(slot_minutes BETWEEN 15 AND 240),
    capacity integer NOT NULL DEFAULT 1 CHECK(capacity BETWEEN 1 AND 100),
    buffer_minutes integer NOT NULL DEFAULT 0 CHECK(buffer_minutes BETWEEN 0 AND 240),
    schedule_rules jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE TABLE fitting_appointments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_id uuid NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','CONFIRMED','COMPLETED','CANCELLED','NO_SHOW')),
    notes text,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,customer_id) REFERENCES customer_profiles(shop_id,id),
    CHECK(starts_at < ends_at)
);
CREATE INDEX ix_fitting_time ON fitting_appointments(shop_id,starts_at,ends_at);
CREATE TABLE fitting_items (
    shop_id uuid NOT NULL,
    appointment_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    PRIMARY KEY(shop_id,appointment_id,variant_id),
    FOREIGN KEY(shop_id,appointment_id) REFERENCES fitting_appointments(shop_id,id),
    FOREIGN KEY(shop_id,variant_id) REFERENCES product_variants(shop_id,id)
);
CREATE TABLE alteration_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    order_id uuid,
    customer_id uuid,
    request_detail text NOT NULL,
    assigned_to_user_id uuid REFERENCES app_users(id),
    due_at timestamptz,
    fee_amount numeric(14,2) NOT NULL DEFAULT 0 CHECK(fee_amount>=0),
    needs_restoration boolean NOT NULL DEFAULT false,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','IN_PROGRESS','DONE','RESTORING','CANCELLED')),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,customer_id) REFERENCES customer_profiles(shop_id,id)
);
CREATE TABLE delivery_tasks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    direction varchar(16) NOT NULL CHECK(direction IN ('OUTBOUND','RETURN')),
    method varchar(24) NOT NULL CHECK(method IN ('IN_STORE','LOCAL_COURIER')),
    status varchar(28) NOT NULL DEFAULT 'PENDING'
      CHECK(status IN ('PENDING','ASSIGNED','IN_TRANSIT','HANDED_OVER','FAILED','CANCELLED')),
    scheduled_at timestamptz,
    handover_at timestamptz,
    address_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
    delivery_fee numeric(14,2) NOT NULL DEFAULT 0 CHECK(delivery_fee >= 0),
    handover_evidence jsonb NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id)
);
CREATE TABLE return_batches (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    received_at timestamptz NOT NULL,
    receiver_user_id uuid NOT NULL REFERENCES app_users(id),
    notes text,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id)
);
CREATE TABLE return_batch_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    allocation_id uuid NOT NULL,
    rental_unit_id uuid NOT NULL,
    condition_code varchar(30) NOT NULL CHECK(condition_code IN ('NORMAL','CLEANING_NEEDED','DAMAGED','MISSING_ACCESSORY')),
    inspection_notes text,
    UNIQUE(shop_id,id), UNIQUE(shop_id,allocation_id),
    FOREIGN KEY(shop_id,batch_id) REFERENCES return_batches(shop_id,id),
    FOREIGN KEY(shop_id,allocation_id) REFERENCES rental_allocations(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id)
);
CREATE TABLE rental_incidents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    rental_unit_id uuid,
    incident_type varchar(30) NOT NULL CHECK(incident_type IN ('LATE','DAMAGED','LOST','MISSING_ACCESSORY','OTHER')),
    description text NOT NULL,
    proposed_fee numeric(14,2) CHECK(proposed_fee >= 0),
    final_fee numeric(14,2) CHECK(final_fee >= 0),
    status varchar(24) NOT NULL DEFAULT 'REPORTED' CHECK(status IN ('REPORTED','PENDING_SETTLEMENT','SETTLED','WAIVED')),
    resolved_note text,
    resolved_by uuid REFERENCES app_users(id),
    resolved_at timestamptz,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,rental_unit_id) REFERENCES rental_units(shop_id,id)
);

-- 05. Payment obligations / manual verification / refundable deposit ledger
CREATE TABLE payment_obligations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    kind varchar(32) NOT NULL CHECK(kind IN ('ADVANCE','RENTAL_BALANCE','SECURITY_DEPOSIT','DELIVERY','ALTERATION','INCIDENT_CHARGE')),
    amount_due numeric(14,2) NOT NULL CHECK(amount_due >= 0),
    reference_incident_id uuid,
    status varchar(24) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','PARTIALLY_PAID','PAID','WAIVED','CANCELLED')),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,reference_incident_id) REFERENCES rental_incidents(shop_id,id)
);
CREATE TABLE payment_transactions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    obligation_id uuid,
    kind varchar(20) NOT NULL CHECK(kind IN ('COLLECTION','REFUND')),
    method varchar(24) NOT NULL CHECK(method IN ('CASH','BANK_TRANSFER')),
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','VERIFIED','REJECTED','REVERSED')),
    amount numeric(14,2) NOT NULL CHECK(amount > 0),
    idempotency_key varchar(120) NOT NULL,
    external_reference varchar(120),
    verified_by uuid REFERENCES app_users(id),
    verified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id), UNIQUE(shop_id,idempotency_key),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id),
    FOREIGN KEY(shop_id,obligation_id) REFERENCES payment_obligations(shop_id,id)
);
CREATE TABLE deposit_accounts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','SETTLING','CLOSED')),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE(shop_id,id), UNIQUE(shop_id,order_id),
    FOREIGN KEY(shop_id,order_id) REFERENCES rental_orders(shop_id,id)
);
CREATE TABLE deposit_movements (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    account_id uuid NOT NULL,
    transaction_id uuid,
    incident_id uuid,
    movement_type varchar(32) NOT NULL CHECK(movement_type IN ('COLLECT','REFUND','APPLY_CHARGE','CORRECTION')),
    signed_amount numeric(14,2) NOT NULL CHECK(signed_amount <> 0),
    idempotency_key varchar(120) NOT NULL,
    recorded_by uuid NOT NULL REFERENCES app_users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id), UNIQUE(shop_id,idempotency_key),
    FOREIGN KEY(shop_id,account_id) REFERENCES deposit_accounts(shop_id,id),
    FOREIGN KEY(shop_id,transaction_id) REFERENCES payment_transactions(shop_id,id),
    FOREIGN KEY(shop_id,incident_id) REFERENCES rental_incidents(shop_id,id)
);
-- Direction convention: COLLECT positive; REFUND/APPLY_CHARGE negative;
-- CORRECTION signed +/- with mandatory human-audited reason in the service-layer record.
CREATE TABLE deposit_refund_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL,
    account_id uuid NOT NULL,
    amount numeric(14,2) NOT NULL CHECK(amount > 0),
    status varchar(24) NOT NULL DEFAULT 'PENDING'
      CHECK(status IN ('PENDING','APPROVED','PROCESSING','VERIFIED_REFUNDED','REJECTED','CANCELLED')),
    reason text NOT NULL,
    early_partial boolean NOT NULL DEFAULT false,
    requested_by uuid NOT NULL REFERENCES app_users(id),
    approved_by uuid REFERENCES app_users(id),
    payment_transaction_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,account_id) REFERENCES deposit_accounts(shop_id,id),
    FOREIGN KEY(shop_id,payment_transaction_id) REFERENCES payment_transactions(shop_id,id)
);
CREATE TABLE audit_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid REFERENCES shops(id),
    actor_user_id uuid REFERENCES app_users(id),
    action varchar(100) NOT NULL,
    aggregate_type varchar(100) NOT NULL,
    aggregate_id uuid,
    before_data jsonb,
    after_data jsonb,
    correlation_id varchar(100),
    occurred_at timestamptz NOT NULL DEFAULT now()
);

-- 06. Subscription SaaS billing (distinct from shop customer rental payments)
CREATE TABLE saas_plans (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(32) NOT NULL UNIQUE,
    name varchar(100) NOT NULL,
    staff_limit integer NOT NULL CHECK(staff_limit >= 0),
    rental_unit_limit integer NOT NULL CHECK(rental_unit_limit >= 0),
    ai_quota_limit integer NOT NULL DEFAULT 0 CHECK(ai_quota_limit >= 0),
    price_per_month numeric(14,2),
    is_active boolean NOT NULL DEFAULT true
);
CREATE TABLE shop_subscriptions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    plan_id uuid NOT NULL REFERENCES saas_plans(id),
    status varchar(24) NOT NULL CHECK(status IN ('TRIALING','ACTIVE','GRACE_PERIOD','RESTRICTED','CANCELLED')),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    grace_ends_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(shop_id,id), CHECK(starts_at < ends_at)
);
CREATE TABLE saas_invoices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    subscription_id uuid NOT NULL,
    amount numeric(14,2) NOT NULL CHECK(amount >= 0),
    status varchar(24) NOT NULL DEFAULT 'UNPAID' CHECK(status IN ('UNPAID','PAID','VOID')),
    due_at timestamptz,
    verified_by uuid REFERENCES app_users(id),
    verified_at timestamptz,
    UNIQUE(shop_id,id),
    FOREIGN KEY(shop_id,subscription_id) REFERENCES shop_subscriptions(shop_id,id)
);

-- 07. Reliable in-app / email notification
CREATE TABLE outbox_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid REFERENCES shops(id),
    event_type varchar(140) NOT NULL,
    aggregate_id uuid,
    payload jsonb NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','PROCESSING','PUBLISHED','FAILED')),
    attempts integer NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    published_at timestamptz
);
CREATE INDEX ix_outbox_dispatch ON outbox_events(status,next_attempt_at);
CREATE TABLE notifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid REFERENCES shops(id),
    recipient_user_id uuid NOT NULL REFERENCES app_users(id),
    channel varchar(20) NOT NULL CHECK(channel IN ('IN_APP','EMAIL')),
    template_code varchar(100) NOT NULL,
    payload jsonb NOT NULL DEFAULT '{}'::jsonb,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','SENT','FAILED','READ')),
    dedupe_key varchar(140) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz
);

-- Phase 2 AI photo / quota tables should be added in a separate migration after privacy/vendor due diligence.
-- INVARIANTS NOT FULLY CAPTURED IN DDL (require transactional service-layer + tests):
--  1. Two-stage hold (1A) & Staff Review Hold (2A): reservation_holds run AWAITING_TRANSFER (15m, max +1x15m) ->
--     upon customer transfer report with ref/proof, move to AWAITING_VERIFICATION bounded by shop working hours
--     (with anti-abuse cap on false reports). Complex/group PENDING_REVIEW orders allow STAFF_REVIEW_HOLD (60-120m).
--     A hold ACTIVE after expires_at must be expired under an ordered row lock before reallocating.
--  2. The exact allocation's item/hold/order/variant links must agree (composite shop FKs alone are not enough).
--     When an order includes Alteration (8A), block_start_at = pickup_at - pre_pickup_buffer_hours so GiST protects tailor time.
--  3. Unit's condition, unavailability, shop subscription and booking rules must pass before allocation.
--     Main garments use serialized QR (counted in T4A quota); standard included accessories use checklist on Product/Variant (7A).
--     Late pickup is not auto-cancelled by cron, but past pickup_at + pickup_no_show_hours Manager/Owner may execute
--     CANCEL_NO_SHOW with contact log, applying Z4A snapshot fee and releasing QR immediately (3A).
--  4. A partial/full deposit refund must reserve available refundable funds before manual transfer verification;
--     lock deposit_accounts row, subtract verified refunds, charge applications, pending refund requests, AND
--     open_incident_exposure = SUM(COALESCE(final_fee, proposed_fee)) for all non-closed incidents (REPORTED/PENDING_SETTLEMENT/DISPUTED) (5A).
--  5. A charge cannot be both collected in cash and applied against the deposit beyond the outstanding obligation.
--     Disputed incident fees (DISPUTED) are resolved manually by Owner/Manager (SETTLED with evidence or WAIVED) to close DepositAccount (5A).
--  6. Confirming a payment by manual bank transfer requires independent actual receipt verification.
--  7. Fitting capacity (default 30m per O1A, aligned in V10+) must be checked transactionally; quick storefront fitting
--     booking via Name + Phone (rate-limited) links customer_profiles(user_id nullable) and never holds a rental unit (6A).
--  8. End-to-end tenant isolation requires security and query scoping; shop_id columns do not suffice alone.

-- AUTH IMPLEMENTATION INVARIANTS (enforce in Spring Boot transactional auth service):
-- A. Login: verify password and user status; create auth_session + first refresh token hash atomically.
--    Return short-lived JWT access token with sid claim; set opaque refresh secret only as HttpOnly cookie.
-- B. Refresh POST: hash cookie token; lock auth_session / refresh row FOR UPDATE; verify active,
--    unused, not expired, not revoked, and parent session not revoked / absolute-expired.
--    Mark old token used_at; generate new cryptographically random secret and store its hash + parent_token_id;
--    update session last_used_at; return new access JWT and rotate Set-Cookie in SAME transaction outcome.
--    New token expiry = min(now()+idle_TTL, session.absolute_expires_at).
-- C. Reuse of a consumed/rotated token: record reuse_detected_at (if appropriate), revoke whole session,
--    revoke all active descendants; reject. Client must serialize refresh calls (single-flight), because
--    benign concurrent refresh requests with same old token otherwise appear as replay.
-- D. Logout current device: revoke session and outstanding refresh tokens; clear cookie with matching Path.
--    Logout all devices / password reset / account disable: revoke all relevant sessions.
-- E. To invalidate ACCESS JWT immediately after logout, verify sid belongs to a nonrevoked session for
--    authenticated requests (DB or cache with reliable invalidation); otherwise old JWT remains valid
--    until exp (15-min example). Check live shop membership and permissions on every tenant action.
-- F. Cookie-authenticated POST login/refresh/logout needs CSRF and Origin checking; restrictive CORS,
--    HTTPS/HSTS, secure logs (no raw JWT/refresh), rate-limit login/refresh. No localStorage refresh token.
-- G. Access/refresh expiration values are CONFIGURATION proposals, not confirmed business limits:
--    access 15 minutes, idle refresh 7 days, absolute session expiry 30 days.


-- ====================================================================================
-- ADDENDUM v1.2 (06/11/2026) — A02 AI SMART OUTFIT DISCOVERY, DESIGN ONLY / NOT APPLIED
-- Preserve this SQL starter as an architecture example. V1–V9 migrations already applied
-- per user-reported evidence MUST NOT be modified. Never run this proposal as a patch.
-- A02 ships only after pilot R02, AI04–AI12 tests and G7 gate; POC earlier uses fixtures.
-- This design is intentionally COMMENTED OUT until an explicit V(next) migration review.
-- ====================================================================================
/*
-- Example FORWARD-ONLY migration draft (replace V(next) with actual next Flyway number).
-- Requires existing shops(id), products(shop_id,id) composite unique / FK validation.
-- No pgvector DDL or fixed vector dimension until embedding provider/model is chosen.

CREATE TABLE ai_catalog_index_state (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    product_id uuid NOT NULL,
    source_hash char(64) NOT NULL CHECK (source_hash ~ '^[0-9a-f]{64}$'),
    index_version varchar(80) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('PENDING','INDEXED','FAILED','DELETE_PENDING')),
    last_error_code varchar(100),
    indexed_at timestamptz,
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (shop_id, product_id),
    FOREIGN KEY (shop_id, product_id) REFERENCES products(shop_id, id) ON DELETE CASCADE
);
CREATE INDEX ix_ai_catalog_index_state_status ON ai_catalog_index_state(status, updated_at);
CREATE INDEX ix_ai_catalog_index_state_shop ON ai_catalog_index_state(shop_id, status);

-- Embedding / hybrid search implementation is a separate provider/adapter decision:
--  * Vector index must filter by shop_id on every query.
--  * No PII/private customer photos/garment measurements of customers in index.
--  * Catalog publish/update/unpublish must be versioned, retryable and idempotent.
--  * Java rechecks shop ownership, visibility, authoritative pricing and QR/time.
--  * Retention and logs for raw user search text require privacy review first.
*/


-- ====================================================================================
-- ADDENDUM v1.3 (04/12/2026) — APPROVED BUSINESS ALIGNMENTS (1A–8A), FORWARD-ONLY V10+ DRAFT
-- DO NOT modify applied V1–V9 migrations. Apply these alignments via V10+ migrations
-- when implementing B03/B06/B08/B09/B10/B11.
-- ====================================================================================
/*
-- 1. (8A / O1A) Align fitting_policies default slot_minutes from 60 -> 30 minutes
ALTER TABLE fitting_policies
    ALTER COLUMN slot_minutes SET DEFAULT 30;

-- 2. (8A / T3A / B03-08) Separate shop_invitations table (since V3 shop_memberships.user_id is NOT NULL)
CREATE TABLE shop_invitations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    email varchar(320) NOT NULL,
    role_id uuid NOT NULL,
    token_hash char(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    status varchar(24) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'EXPIRED', 'REVOKED')),
    invited_by uuid NOT NULL REFERENCES app_users(id),
    expires_at timestamptz NOT NULL,
    accepted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (shop_id, id),
    FOREIGN KEY (shop_id, role_id) REFERENCES shop_roles(shop_id, id)
);
CREATE UNIQUE INDEX ux_shop_invitations_pending_email
    ON shop_invitations(shop_id, lower(email))
    WHERE status = 'PENDING';

-- 3. (5A / 8A / F6A) Add 'DISPUTED' status to rental_incidents for customer fee objections
ALTER TABLE rental_incidents
    DROP CONSTRAINT IF EXISTS rental_incidents_status_check;
ALTER TABLE rental_incidents
    ADD CONSTRAINT rental_incidents_status_check
        CHECK (status IN ('REPORTED', 'DISPUTED', 'PENDING_SETTLEMENT', 'SETTLED', 'WAIVED'));

-- 4. (1A / 2A) Two-stage hold & Staff Review Hold tracking on reservation_holds + operating hours on shop_settings
ALTER TABLE reservation_holds
    ADD COLUMN hold_stage varchar(32) NOT NULL DEFAULT 'AWAITING_TRANSFER'
        CHECK (hold_stage IN ('AWAITING_TRANSFER', 'AWAITING_VERIFICATION', 'STAFF_REVIEW_HOLD')),
    ADD COLUMN transfer_reported_at timestamptz,
    ADD COLUMN transfer_proof_ref varchar(160);

ALTER TABLE shop_settings
    ADD COLUMN business_hours jsonb NOT NULL DEFAULT '{"open":"08:30","close":"21:30"}'::jsonb,
    ADD COLUMN verification_sla_minutes integer NOT NULL DEFAULT 180 CHECK (verification_sla_minutes > 0),
    ADD COLUMN auto_hold_max_items integer NOT NULL DEFAULT 5 CHECK (auto_hold_max_items > 0),
    ADD COLUMN pickup_no_show_hours integer NOT NULL DEFAULT 6 CHECK (pickup_no_show_hours > 0),
    ADD COLUMN late_return_grace_minutes integer NOT NULL DEFAULT 60 CHECK (late_return_grace_minutes >= 0),
    ADD COLUMN alteration_pre_buffer_hours integer NOT NULL DEFAULT 24 CHECK (alteration_pre_buffer_hours >= 0);

-- 5. (7A / O4A / B09-05) Included accessories checklist on products/variants & return inspection
ALTER TABLE products
    ADD COLUMN included_accessories jsonb NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE return_batch_items
    ADD COLUMN accessories_check jsonb NOT NULL DEFAULT '[]'::jsonb;

-- 6. (6A / 1A / B11) Sale orders linked to customer_profiles (supports Storefront AppUser AND Walk-in/POS)
--    plus optional replacement_for_return_id for size/color exchange inheriting snapshot price (S5A / 6A).
CREATE TABLE sale_orders (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_id uuid NOT NULL,
    public_code varchar(60) NOT NULL,
    order_channel varchar(24) NOT NULL DEFAULT 'STOREFRONT'
        CHECK (order_channel IN ('STOREFRONT', 'IN_STORE_POS')),
    order_status varchar(32) NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (order_status IN ('PENDING_PAYMENT', 'PAID', 'PACKING', 'SHIPPED', 'COMPLETED', 'CANCELLED')),
    payment_status varchar(32) NOT NULL DEFAULT 'UNPAID'
        CHECK (payment_status IN ('UNPAID', 'AWAITING_VERIFICATION', 'VERIFIED', 'REFUNDED', 'PARTIALLY_REFUNDED')),
    hold_stage varchar(32) NOT NULL DEFAULT 'AWAITING_TRANSFER'
        CHECK (hold_stage IN ('AWAITING_TRANSFER', 'AWAITING_VERIFICATION', 'CONSUMED', 'RELEASED')),
    hold_expires_at timestamptz,
    replacement_for_return_id uuid,
    delivery_fee_snapshot numeric(14,2) NOT NULL DEFAULT 0 CHECK (delivery_fee_snapshot >= 0),
    total_amount_snapshot numeric(14,2) NOT NULL DEFAULT 0 CHECK (total_amount_snapshot >= 0),
    idempotency_key varchar(120) NOT NULL,
    placed_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (shop_id, id),
    UNIQUE (shop_id, public_code),
    UNIQUE (shop_id, idempotency_key),
    FOREIGN KEY (shop_id, customer_id) REFERENCES customer_profiles(shop_id, id)
);
*/
