-- Official = signed canonical HEADER V3 / account_type=1. Legacy USER_PARAM is not proof.
BEGIN;
CREATE OR REPLACE FUNCTION shine_is_primary(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM account_identity_state
                   WHERE login=LOWER(p_login) AND account_type=1)
$$;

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
        CASE WHEN LOWER(BTRIM(COALESCE(v_account_role, ''))) = 'non_voting'
             THEN 'non_voting' ELSE NULL END);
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

-- Remove obsolete legacy Primary projections, leaving the original signed history intact.
-- The shared predicate also serves social graph confirmations; refresh affected projections.
DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN
        UPDATE user_profile_state ups SET account_role=NULL
        WHERE ups.account_role='primary' AND NOT shine_is_primary(ups.login)
        RETURNING login
    LOOP
        PERFORM shine_refresh_related_user_stats(r.login);
    END LOOP;
END $$;

-- Recalculate both qualified counters, not the all-accounts count.
-- The aggregate returns zeros even if no qualifying reaction exists.
UPDATE message_stats ms SET (primary_likes_count, shining_likes_count) = (
    SELECT COUNT(*) FILTER (WHERE shine_is_primary(rs.from_login))::INTEGER,
           COUNT(*) FILTER (WHERE shine_is_primary(rs.from_login) AND shine_is_shining(rs.from_login))::INTEGER
    FROM reactions_state rs
    WHERE rs.reaction_type=1 AND rs.last_sub_type=1
      AND rs.to_login=ms.to_login AND rs.to_block_number=ms.to_block_number
      AND rs.to_block_hash=ms.to_block_hash
);
UPDATE db_schema_version SET schema_version=47,
    updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
COMMIT;
