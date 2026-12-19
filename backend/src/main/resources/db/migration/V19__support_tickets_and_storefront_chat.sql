-- V19: Support Tickets (Shop -> Platform Admin + AI Auto-Triage) & Storefront Chat (AI Stylist Concierge)

-- 1. Support Tickets
CREATE TABLE support_tickets (
    id uuid PRIMARY KEY,
    ticket_code varchar(32) NOT NULL UNIQUE,
    shop_id uuid NOT NULL REFERENCES shops(id),
    created_by_user_id uuid NOT NULL REFERENCES app_users(id),
    category varchar(32) NOT NULL CHECK (category IN (
        'BUG_SYSTEM', 'BILLING_SAAS', 'ORDER_PAYMENT', 'ACCOUNT_ACCESS', 'FEATURE_REQUEST', 'OTHER'
    )),
    priority varchar(16) NOT NULL DEFAULT 'MEDIUM' CHECK (priority IN (
        'LOW', 'MEDIUM', 'HIGH', 'URGENT'
    )),
    status varchar(24) NOT NULL DEFAULT 'OPEN' CHECK (status IN (
        'OPEN', 'IN_PROGRESS', 'WAITING_SHOP', 'RESOLVED', 'CLOSED'
    )),
    subject varchar(200) NOT NULL,
    description text NOT NULL,
    page_url varchar(500),
    attachments jsonb NOT NULL DEFAULT '[]'::jsonb,
    ai_triage_status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (ai_triage_status IN (
        'PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'SKIPPED'
    )),
    ai_triage_attempts integer NOT NULL DEFAULT 0,
    ai_triage_next_attempt_at timestamptz NOT NULL DEFAULT now(),
    ai_triage_result jsonb,
    assigned_admin_user_id uuid REFERENCES app_users(id),
    resolved_at timestamptz,
    closed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_support_tickets_shop_status_updated
    ON support_tickets (shop_id, status, updated_at DESC);

CREATE INDEX ix_support_tickets_triage_queue
    ON support_tickets (ai_triage_status, ai_triage_next_attempt_at)
    WHERE ai_triage_status = 'PENDING';

CREATE INDEX ix_support_tickets_status_priority_updated
    ON support_tickets (status, priority, updated_at DESC);

-- 2. Support Ticket Messages
CREATE TABLE support_ticket_messages (
    id uuid PRIMARY KEY,
    ticket_id uuid NOT NULL REFERENCES support_tickets(id) ON DELETE CASCADE,
    sender_user_id uuid NOT NULL REFERENCES app_users(id),
    sender_role varchar(24) NOT NULL CHECK (sender_role IN ('SHOP_MEMBER', 'PLATFORM_ADMIN')),
    body text NOT NULL,
    attachments jsonb NOT NULL DEFAULT '[]'::jsonb,
    is_internal_note boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_support_ticket_messages_ticket_created
    ON support_ticket_messages (ticket_id, created_at ASC);

-- 3. Storefront Chat Conversations
CREATE TABLE chat_conversations (
    id uuid PRIMARY KEY,
    shop_id uuid NOT NULL REFERENCES shops(id),
    customer_user_id uuid REFERENCES app_users(id),
    customer_profile_id uuid REFERENCES customer_profiles(id),
    visitor_token_hash varchar(64),
    guest_name varchar(120),
    guest_phone varchar(32),
    status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED')),
    ai_mode varchar(20) NOT NULL DEFAULT 'AI_ACTIVE' CHECK (ai_mode IN (
        'AI_ACTIVE', 'HUMAN_HANDOFF', 'AI_DISABLED'
    )),
    ai_summary text,
    ai_turns_used integer NOT NULL DEFAULT 0,
    last_message_preview varchar(300),
    last_message_at timestamptz NOT NULL DEFAULT now(),
    unread_for_shop integer NOT NULL DEFAULT 0,
    unread_for_customer integer NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_chat_conversations_shop_status_updated
    ON chat_conversations (shop_id, status, last_message_at DESC);

CREATE INDEX ix_chat_conversations_shop_visitor_hash
    ON chat_conversations (shop_id, visitor_token_hash)
    WHERE visitor_token_hash IS NOT NULL;

CREATE INDEX ix_chat_conversations_shop_customer_user
    ON chat_conversations (shop_id, customer_user_id)
    WHERE customer_user_id IS NOT NULL;

-- 4. Storefront Chat Messages
CREATE TABLE chat_messages (
    id uuid PRIMARY KEY,
    conversation_id uuid NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    shop_id uuid NOT NULL REFERENCES shops(id),
    sender_type varchar(20) NOT NULL CHECK (sender_type IN (
        'CUSTOMER', 'SHOP_STAFF', 'AI_STYLIST', 'SYSTEM'
    )),
    sender_user_id uuid REFERENCES app_users(id),
    body text NOT NULL,
    attachments jsonb NOT NULL DEFAULT '[]'::jsonb,
    structured_cards jsonb NOT NULL DEFAULT '[]'::jsonb,
    metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_chat_messages_conversation_created
    ON chat_messages (conversation_id, created_at ASC);

CREATE INDEX ix_chat_messages_shop_sender_created
    ON chat_messages (shop_id, sender_type, created_at DESC);

-- 5. Extend shop_settings for AI Stylist configuration
ALTER TABLE shop_settings
    ADD COLUMN ai_stylist_enabled boolean NOT NULL DEFAULT true,
    ADD COLUMN ai_stylist_persona text,
    ADD COLUMN ai_monthly_turn_limit integer NOT NULL DEFAULT 500 CHECK (ai_monthly_turn_limit >= 0);
