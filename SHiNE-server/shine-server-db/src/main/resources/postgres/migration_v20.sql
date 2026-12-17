-- Notifications v2: three categories + signed seen watermarks.

ALTER TABLE user_notifications_state
    DROP CONSTRAINT IF EXISTS user_notifications_state_notification_kind_check;
ALTER TABLE user_notifications_state
    ADD CONSTRAINT user_notifications_state_notification_kind_check
    CHECK (notification_kind IN ('reply', 'connection', 'event'));

CREATE TABLE IF NOT EXISTS user_notification_seen_state (
    owner_login       VARCHAR(60) NOT NULL,
    category          TEXT NOT NULL CHECK (category IN ('replies', 'connections', 'events')),
    seen_at_ms        BIGINT NOT NULL DEFAULT 0,
    signed_blob       BYTEA NOT NULL,
    signed_at_ms      BIGINT NOT NULL,
    updated_at_ms     BIGINT NOT NULL,
    PRIMARY KEY (owner_login, category)
);

UPDATE db_schema_version SET schema_version = 20 WHERE id = 1;
