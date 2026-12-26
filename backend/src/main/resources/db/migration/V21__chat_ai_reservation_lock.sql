-- V21: Atomic AI turn reservation lock column on chat_conversations

ALTER TABLE chat_conversations
    ADD COLUMN ai_inflight_until timestamptz;
