BEGIN;

ALTER TABLE signed_messages
    DROP CONSTRAINT IF EXISTS signed_messages_from_login_fkey;

ALTER TABLE signed_messages
    DROP CONSTRAINT IF EXISTS signed_messages_to_login_fkey;

ALTER TABLE signed_direct_messages_history
    DROP CONSTRAINT IF EXISTS signed_direct_messages_history_from_login_fkey;

ALTER TABLE signed_direct_messages_history
    DROP CONSTRAINT IF EXISTS signed_direct_messages_history_to_login_fkey;

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 6, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
