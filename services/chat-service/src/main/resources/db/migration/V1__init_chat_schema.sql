CREATE TABLE conversations (
    id            UUID PRIMARY KEY,
    workspace_id  UUID         NOT NULL,
    owner_id      UUID         NOT NULL,
    title         VARCHAR(200) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_conversations_workspace_owner ON conversations (workspace_id, owner_id);

CREATE TABLE messages (
    id               UUID PRIMARY KEY,
    conversation_id  UUID         NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role             VARCHAR(20)  NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content          TEXT         NOT NULL,
    citations        JSONB,
    model_used       VARCHAR(100),
    latency_ms       INT,
    idempotency_key  VARCHAR(100),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_messages_conversation_created ON messages (conversation_id, created_at);
CREATE UNIQUE INDEX uq_messages_conv_idempotency
    ON messages (conversation_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
