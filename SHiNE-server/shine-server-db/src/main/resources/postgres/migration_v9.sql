BEGIN;

CREATE TABLE IF NOT EXISTS user_settings (
    login         TEXT NOT NULL REFERENCES solana_user_pda_current(login),
    setting_type  INTEGER NOT NULL,
    setting_key   TEXT NOT NULL,
    time_ms       BIGINT NOT NULL,
    value_text    TEXT NOT NULL DEFAULT '',
    value_num     BIGINT NOT NULL DEFAULT 0,
    client_key    TEXT NOT NULL DEFAULT '',
    signature     TEXT NOT NULL DEFAULT '',
    synced        BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (login, setting_type, setting_key)
);

CREATE INDEX IF NOT EXISTS idx_user_settings_login
    ON user_settings(login);

CREATE INDEX IF NOT EXISTS idx_user_settings_synced
    ON user_settings(login, synced, time_ms);

CREATE INDEX IF NOT EXISTS idx_user_settings_type_key
    ON user_settings(setting_type, setting_key);

CREATE TABLE IF NOT EXISTS user_settings_sync_peer_state (
    owner_login              TEXT NOT NULL,
    remote_server_login      TEXT NOT NULL,
    remote_server_url        TEXT NOT NULL,
    cursor_time_ms           BIGINT NOT NULL DEFAULT 0,
    cursor_setting_key       TEXT NOT NULL DEFAULT '',
    bootstrap_completed      BOOLEAN NOT NULL DEFAULT FALSE,
    last_sync_at_ms          BIGINT,
    last_error               TEXT,
    updated_at_ms            BIGINT NOT NULL,
    PRIMARY KEY (owner_login, remote_server_login)
);

CREATE INDEX IF NOT EXISTS idx_user_settings_sync_peer_state_owner
    ON user_settings_sync_peer_state(owner_login);

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 9, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
