BEGIN;

CREATE TABLE IF NOT EXISTS dm_dialog_state (
    owner_login                   TEXT NOT NULL,
    peer_login                    TEXT NOT NULL,
    relation_flag                 TEXT NOT NULL DEFAULT 'none',
    last_message_blob_b64         TEXT NOT NULL DEFAULT '',
    last_message_key              TEXT NOT NULL DEFAULT '',
    last_message_type             INTEGER NOT NULL DEFAULT 0,
    last_message_time_ms          BIGINT NOT NULL DEFAULT 0,
    last_message_revision_ms      BIGINT NOT NULL DEFAULT 0,
    unread_count                  INTEGER NOT NULL DEFAULT 0,
    last_read_receipt_time_ms     BIGINT NOT NULL DEFAULT 0,
    updated_at_ms                 BIGINT NOT NULL,
    PRIMARY KEY (owner_login, peer_login)
);

ALTER TABLE IF EXISTS dm_dialog_state
    ADD COLUMN IF NOT EXISTS last_message_blob_b64 TEXT NOT NULL DEFAULT '';

CREATE INDEX IF NOT EXISTS idx_dm_dialog_state_owner_last_time
    ON dm_dialog_state(owner_login, last_message_time_ms DESC, peer_login);

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 11, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
