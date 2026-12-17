BEGIN;

CREATE TABLE IF NOT EXISTS user_notifications_state (
    owner_login           TEXT NOT NULL REFERENCES solana_user_pda_current(normalized_login),
    notification_kind     TEXT NOT NULL CHECK (notification_kind IN ('reply', 'connection')),
    created_at_ms         BIGINT NOT NULL,
    source_login          TEXT NOT NULL,
    source_bch_name       TEXT NOT NULL,
    source_block_number   INTEGER NOT NULL CHECK (source_block_number >= 0),
    source_block_hash     BYTEA NOT NULL,
    target_login          TEXT,
    target_bch_name       TEXT,
    target_block_number   INTEGER,
    target_block_hash     BYTEA,
    source_msg_sub_type   INTEGER NOT NULL,
    source_text           TEXT NOT NULL DEFAULT '',
    UNIQUE (owner_login, notification_kind, source_bch_name, source_block_number, source_block_hash)
);

CREATE INDEX IF NOT EXISTS idx_user_notifications_state_owner_kind_time
    ON user_notifications_state(owner_login, notification_kind, created_at_ms DESC, source_block_number DESC);

CREATE INDEX IF NOT EXISTS idx_user_notifications_state_owner_time
    ON user_notifications_state(owner_login, created_at_ms DESC);

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 10, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
