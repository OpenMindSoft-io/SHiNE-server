BEGIN;

-- v19: skip user_stats refresh for logins that are absent from solana_user_pda_current.
-- This keeps bootstrap resilient to legacy rows that are still present in blocks.

CREATE OR REPLACE FUNCTION shine_refresh_user_stats(p_login TEXT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    v_now BIGINT := CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT);
BEGIN
    IF p_login IS NULL OR btrim(p_login) = '' THEN RETURN; END IF;
    IF NOT EXISTS (
        SELECT 1
        FROM solana_user_pda_current
        WHERE login = p_login
        LIMIT 1
    ) THEN
        RETURN;
    END IF;

    INSERT INTO user_stats_state(login, owned_public_channels_count, following_users_count,
        following_channels_count, close_friends_count, friends_count,
        primary_confirmations_received_count, primary_confirmations_given_count,
        shine_confirmations_received_count, shine_confirmations_given_count, updated_at_ms)
    SELECT p_login,
        (SELECT COUNT(*)::INT FROM channel_names_state cn WHERE LOWER(cn.owner_login)=LOWER(p_login) AND cn.channel_type_code=1),
        0,
        (SELECT COUNT(*)::INT FROM connections_state cs JOIN channel_names_state cn
            ON cn.owner_bch_name=cs.to_bch_name AND cn.channel_root_block_number=cs.to_block_number AND cn.channel_root_block_hash=cs.to_block_hash
            WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=30 AND cn.channel_type_code=1),
        (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=10),
        (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs
            WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=14
              AND NOT EXISTS (SELECT 1 FROM connections_state cf WHERE LOWER(cf.login)=LOWER(p_login) AND LOWER(cf.to_login)=LOWER(cs.to_login) AND cf.rel_type=10)),
        (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM connections_state cs
            WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=80
              AND shine_is_primary(cs.login) AND shine_target_accepts_primary_confirmation(p_login)),
        (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs
            WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=80
              AND shine_is_primary(p_login) AND shine_target_accepts_primary_confirmation(cs.to_login)),
        (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM connections_state cs
            WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=70
              AND shine_is_primary(cs.login) AND shine_is_shining(cs.login) AND shine_target_accepts_shine_confirmation(p_login)),
        (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs
            WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=70
              AND shine_is_primary(p_login) AND shine_is_shining(p_login) AND shine_target_accepts_shine_confirmation(cs.to_login)),
        v_now
    ON CONFLICT (login) DO UPDATE SET
        owned_public_channels_count=EXCLUDED.owned_public_channels_count,
        following_users_count=0,
        following_channels_count=EXCLUDED.following_channels_count,
        close_friends_count=EXCLUDED.close_friends_count,
        friends_count=EXCLUDED.friends_count,
        primary_confirmations_received_count=EXCLUDED.primary_confirmations_received_count,
        primary_confirmations_given_count=EXCLUDED.primary_confirmations_given_count,
        shine_confirmations_received_count=EXCLUDED.shine_confirmations_received_count,
        shine_confirmations_given_count=EXCLUDED.shine_confirmations_given_count,
        updated_at_ms=EXCLUDED.updated_at_ms;
END;
$$;

CREATE OR REPLACE FUNCTION shine_refresh_related_user_stats(p_login TEXT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE r RECORD;
BEGIN
    PERFORM shine_refresh_user_stats(p_login);
    FOR r IN
        SELECT DISTINCT x.login FROM (
            SELECT cs.login FROM connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type IN (70,80)
            UNION
            SELECT cs.to_login AS login FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type IN (70,80)
        ) x
    LOOP
        PERFORM shine_refresh_user_stats(r.login);
    END LOOP;
END;
$$;

COMMIT;
