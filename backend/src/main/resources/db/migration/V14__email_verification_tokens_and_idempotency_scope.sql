-- ============================================
-- DipXinh V14 - Email Verification, Action Tokens & Idempotency Scope
-- ============================================

ALTER TABLE app_users
    ADD COLUMN IF NOT EXISTS email_verified_at timestamptz;

-- Backfill existing users so legacy/seed accounts are not locked out
UPDATE app_users
SET email_verified_at = created_at
WHERE email_verified_at IS NULL;

CREATE TABLE IF NOT EXISTS user_action_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    token_type varchar(32) NOT NULL
        CHECK (token_type IN ('EMAIL_VERIFY', 'PASSWORD_RESET')),
    token_hash varchar(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_user_action_tokens_lookup
    ON user_action_tokens(user_id, token_type, created_at DESC);

ALTER TABLE order_idempotency_keys
    ADD COLUMN IF NOT EXISTS actor_user_id uuid,
    ADD COLUMN IF NOT EXISTS target_order_id uuid;

ALTER TABLE sale_idempotency_keys
    ADD COLUMN IF NOT EXISTS actor_user_id uuid,
    ADD COLUMN IF NOT EXISTS target_order_id uuid;
