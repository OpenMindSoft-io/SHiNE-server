-- HEADER V3: производные данные хранятся рядом с физическим блоком #0.
-- V1/V2: NULL, прежняя логика профиля. Указанные аккаунты не меняют никакие голоса.
BEGIN;
ALTER TABLE blocks_store ADD COLUMN header_account_type SMALLINT;
ALTER TABLE blocks_store ADD COLUMN header_previous_accounts TEXT[];
ALTER TABLE blocks_store ADD CONSTRAINT chk_header_identity CHECK (
    (header_account_type IS NULL AND header_previous_accounts IS NULL) OR
    (block_number=0 AND msg_type=0 AND msg_sub_type=0
     AND header_account_type IS NOT NULL AND header_account_type IN (0,1)
     AND header_previous_accounts IS NOT NULL AND cardinality(header_previous_accounts)<=10
     AND (header_account_type=1 OR cardinality(header_previous_accounts)=0)));
CREATE VIEW account_identity_state AS
SELECT LOWER(b.login) AS login, b.header_account_type AS account_type,
       3 AS header_version, b.block_hash AS header_hash, b.header_previous_accounts AS previous_accounts
FROM blocks_store b
WHERE b.block_number=0 AND b.header_account_type IS NOT NULL
  AND b.fork_number=shine_active_fork(b.login,0);
CREATE VIEW account_predecessors AS
SELECT i.login, p.previous_login
FROM account_identity_state i CROSS JOIN LATERAL unnest(i.previous_accounts) AS p(previous_login);

CREATE OR REPLACE FUNCTION shine_refresh_user_profile(p_login TEXT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    v_first_name TEXT := '';
    v_last_name TEXT := '';
    v_ava_ar TEXT := '';
    v_account_role TEXT := NULL;
    v_shine TEXT := NULL;
    v_updated BIGINT := 0;
BEGIN
    IF p_login IS NULL OR btrim(p_login) = '' THEN RETURN; END IF;

    SELECT COALESCE(MAX(value) FILTER (WHERE param = 'first_name'), ''),
           COALESCE(MAX(value) FILTER (WHERE param = 'last_name'), ''),
           COALESCE(MAX(value) FILTER (WHERE param = 'ava'), ''),
           MAX(value) FILTER (WHERE param = 'account_role'),
           MAX(value) FILTER (WHERE param = 'shine'),
           COALESCE(MAX(time_ms), 0)
    INTO v_first_name, v_last_name, v_ava_ar, v_account_role, v_shine, v_updated
    FROM users_params
    WHERE LOWER(login) = LOWER(p_login);

    v_account_role := COALESCE(
        (SELECT CASE account_type WHEN 1 THEN 'primary' ELSE 'non_voting' END
           FROM account_identity_state WHERE login = LOWER(p_login)),
        LOWER(BTRIM(COALESCE(v_account_role, ''))));
    IF v_account_role NOT IN ('primary', 'non_voting') THEN v_account_role := NULL; END IF;

    v_shine := LOWER(BTRIM(COALESCE(v_shine, '')));
    IF v_shine = 'yes' THEN v_shine := 'shining'; END IF; -- legacy compatibility
    IF v_shine NOT IN ('shining', 'unknown', 'not_interested') THEN v_shine := NULL; END IF;

    INSERT INTO user_profile_state(login, first_name, last_name, ava_ar, account_role, shine_status, updated_at_ms)
    VALUES (p_login, v_first_name, v_last_name, v_ava_ar, v_account_role, v_shine, v_updated)
    ON CONFLICT (login) DO UPDATE SET
        first_name = EXCLUDED.first_name,
        last_name = EXCLUDED.last_name,
        ava_ar = EXCLUDED.ava_ar,
        account_role = EXCLUDED.account_role,
        shine_status = EXCLUDED.shine_status,
        updated_at_ms = EXCLUDED.updated_at_ms;
END;
$$;

-- Вызывать после записи HEADER и при завершении восстановления канонической цепи.
CREATE OR REPLACE FUNCTION shine_refresh_header_identity(p_login TEXT) RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    PERFORM shine_refresh_user_profile(p_login);
    PERFORM shine_refresh_related_user_stats(p_login);
    PERFORM shine_refresh_message_qualified_likes_for_actor(p_login);
END $$;
UPDATE db_schema_version SET schema_version=46,
    updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
COMMIT;
