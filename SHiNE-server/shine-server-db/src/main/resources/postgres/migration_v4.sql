BEGIN;

ALTER TABLE channel_names_state
    ADD COLUMN IF NOT EXISTS ava_ar TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS ava_sha256 TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS ava_size BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS meta_updated_at_ms BIGINT NOT NULL DEFAULT 0;

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 4, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
