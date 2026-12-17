BEGIN;

CREATE INDEX IF NOT EXISTS idx_signed_messages_sync_cursor
    ON signed_messages(target_login, created_at_ms, message_key);

CREATE INDEX IF NOT EXISTS idx_signed_messages_sync_cursor_lower
    ON signed_messages(LOWER(target_login), created_at_ms, message_key);

CREATE INDEX IF NOT EXISTS idx_signed_messages_delete_from_sync_cursor
    ON signed_messages(from_login, created_at_ms, message_key)
    WHERE message_type IN (5, 6, 7, 8);

CREATE INDEX IF NOT EXISTS idx_signed_messages_delete_to_sync_cursor
    ON signed_messages(to_login, created_at_ms, message_key)
    WHERE message_type IN (5, 6, 7, 8);

CREATE INDEX IF NOT EXISTS idx_signed_messages_delete_from_sync_cursor_lower
    ON signed_messages(LOWER(from_login), created_at_ms, message_key)
    WHERE message_type IN (5, 6, 7, 8);

CREATE INDEX IF NOT EXISTS idx_signed_messages_delete_to_sync_cursor_lower
    ON signed_messages(LOWER(to_login), created_at_ms, message_key)
    WHERE message_type IN (5, 6, 7, 8);

CREATE TABLE IF NOT EXISTS dm_sync_peer_state (
    owner_login             TEXT NOT NULL,
    remote_server_login     TEXT NOT NULL,
    remote_server_url       TEXT NOT NULL,
    cursor_stored_at_ms     BIGINT NOT NULL DEFAULT 0,
    cursor_message_key      TEXT NOT NULL DEFAULT '',
    bootstrap_completed     BOOLEAN NOT NULL DEFAULT FALSE,
    last_sync_at_ms         BIGINT,
    last_error              TEXT,
    updated_at_ms           BIGINT NOT NULL,
    PRIMARY KEY (owner_login, remote_server_login)
);

CREATE INDEX IF NOT EXISTS idx_dm_sync_peer_state_owner
    ON dm_sync_peer_state(owner_login);

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 3, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
