BEGIN;

ALTER TABLE solana_user_pda_current
    ADD COLUMN IF NOT EXISTS normalized_login TEXT;

UPDATE solana_user_pda_current
SET normalized_login = LOWER(BTRIM(login))
WHERE normalized_login IS NULL
   OR normalized_login <> LOWER(BTRIM(login));

ALTER TABLE solana_user_pda_current
    ALTER COLUMN normalized_login SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_solana_user_pda_current_normalized_login
    ON solana_user_pda_current(normalized_login);

CREATE INDEX IF NOT EXISTS idx_user_pda_current_normalized_login
    ON solana_user_pda_current(normalized_login);

WITH bad_signed_messages AS (
    SELECT DISTINCT sm.message_key
    FROM signed_messages sm
    LEFT JOIN solana_user_pda_current u_from
      ON u_from.normalized_login = LOWER(BTRIM(sm.from_login))
    LEFT JOIN solana_user_pda_current u_to
      ON u_to.normalized_login = LOWER(BTRIM(sm.to_login))
    WHERE (u_from.login IS NOT NULL AND sm.from_login <> u_from.login)
       OR (u_to.login IS NOT NULL AND sm.to_login <> u_to.login)
)
DELETE FROM signed_message_session_delivery d
USING bad_signed_messages bad
WHERE d.message_key = bad.message_key;

WITH bad_signed_messages AS (
    SELECT DISTINCT sm.message_key
    FROM signed_messages sm
    LEFT JOIN solana_user_pda_current u_from
      ON u_from.normalized_login = LOWER(BTRIM(sm.from_login))
    LEFT JOIN solana_user_pda_current u_to
      ON u_to.normalized_login = LOWER(BTRIM(sm.to_login))
    WHERE (u_from.login IS NOT NULL AND sm.from_login <> u_from.login)
       OR (u_to.login IS NOT NULL AND sm.to_login <> u_to.login)
)
DELETE FROM signed_messages sm
USING bad_signed_messages bad
WHERE sm.message_key = bad.message_key;

DELETE FROM signed_direct_messages_history h
USING solana_user_pda_current u_from,
      solana_user_pda_current u_to
WHERE u_from.normalized_login = LOWER(BTRIM(h.from_login))
  AND u_to.normalized_login = LOWER(BTRIM(h.to_login))
  AND (h.from_login <> u_from.login OR h.to_login <> u_to.login);

DELETE FROM signed_direct_message_replay r
USING solana_user_pda_current u_from
WHERE u_from.normalized_login = LOWER(BTRIM(r.from_login))
  AND r.from_login <> u_from.login;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = current_schema()
          AND table_name = 'direct_messages'
    ) THEN
        DELETE FROM direct_messages d
        USING solana_user_pda_current u_from,
              solana_user_pda_current u_to
        WHERE u_from.normalized_login = LOWER(BTRIM(d.from_login))
          AND u_to.normalized_login = LOWER(BTRIM(d.to_login))
          AND (d.from_login <> u_from.login OR d.to_login <> u_to.login);
    END IF;
END $$;

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 5, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
