-- Channel unread/read projection.
-- The row is created only by a signed SetChannelReadState from the client.
-- New channel publications only increment existing rows.

CREATE TABLE IF NOT EXISTS channel_read_state (
    viewer_login        TEXT NOT NULL REFERENCES solana_user_pda_current(login),
    owner_login         TEXT NOT NULL,
    owner_bch_name      TEXT NOT NULL,
    channel_name        TEXT NOT NULL,
    read_count          BIGINT NOT NULL DEFAULT 0 CHECK (read_count >= 0),
    unread_count        BIGINT NOT NULL DEFAULT 0 CHECK (unread_count >= 0),
    read_updated_at_ms  BIGINT NOT NULL,
    client_key          TEXT NOT NULL,
    read_signature      TEXT NOT NULL,
    updated_at_ms       BIGINT NOT NULL,
    PRIMARY KEY (viewer_login, owner_bch_name, channel_name)
);

CREATE INDEX IF NOT EXISTS idx_channel_read_state_viewer
    ON channel_read_state(viewer_login);

CREATE INDEX IF NOT EXISTS idx_channel_read_state_channel
    ON channel_read_state(owner_bch_name, channel_name);

UPDATE db_schema_version SET schema_version = 21 WHERE id = 1;
