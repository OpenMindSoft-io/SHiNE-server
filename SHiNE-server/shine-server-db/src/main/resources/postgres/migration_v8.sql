BEGIN;

ALTER TABLE connections_state
    DROP CONSTRAINT IF EXISTS connections_state_login_fkey;

ALTER TABLE connections_state
    ADD CONSTRAINT connections_state_login_fkey
        FOREIGN KEY (login) REFERENCES solana_user_pda_current(normalized_login);

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 8, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
