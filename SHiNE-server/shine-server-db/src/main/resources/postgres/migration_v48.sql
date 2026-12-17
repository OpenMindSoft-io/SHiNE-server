-- Только канонический HEADER V3 определяет Primary. История не меняется.
BEGIN;
CREATE OR REPLACE FUNCTION shine_target_accepts_primary_confirmation(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT shine_is_primary(p_login)
$$;
CREATE OR REPLACE FUNCTION shine_target_accepts_shine_confirmation(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT shine_is_primary(p_login) AND NOT EXISTS (
        SELECT 1 FROM user_profile_state WHERE LOWER(login)=LOWER(p_login) AND shine_status='not_interested')
$$;
CREATE OR REPLACE FUNCTION shine_can_confirm_primary(p_actor TEXT,p_target TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT COALESCE(LOWER(p_actor)<>LOWER(p_target)
        AND shine_is_primary(p_actor) AND shine_target_accepts_primary_confirmation(p_target),FALSE)
$$;
CREATE OR REPLACE FUNCTION shine_can_confirm_shine(p_actor TEXT,p_target TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT COALESCE(LOWER(p_actor)<>LOWER(p_target)
        AND shine_is_primary(p_actor) AND shine_is_shining(p_actor)
        AND shine_target_accepts_shine_confirmation(p_target),FALSE)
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
           MAX(value) FILTER (WHERE param = 'shine'),
           COALESCE(MAX(time_ms), 0)
    INTO v_first_name, v_last_name, v_ava_ar, v_shine, v_updated
    FROM users_params
    WHERE LOWER(login) = LOWER(p_login);

    SELECT CASE account_type WHEN 1 THEN 'primary' ELSE 'non_voting' END
      INTO v_account_role FROM account_identity_state WHERE login = LOWER(p_login);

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

CREATE OR REPLACE FUNCTION shine_refresh_user_stats(p_login TEXT) RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE v_now BIGINT:=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT);
BEGIN
 IF p_login IS NULL OR btrim(p_login)='' THEN RETURN; END IF;
 -- Архивная связь может прийти до регистрации цели в локальном каталоге.
 -- Не создавать строку статистики без владельца FK, но сохранить подписанную связь.
 SELECT i.login INTO p_login FROM user_identity_current i WHERE i.normalized_login=LOWER(p_login);
 IF p_login IS NULL THEN RETURN; END IF;
 INSERT INTO user_stats_state(login,owned_public_channels_count,following_users_count,following_channels_count,close_friends_count,friends_count,
   primary_confirmations_received_count,primary_confirmations_given_count,shine_confirmations_received_count,shine_confirmations_given_count,updated_at_ms)
 SELECT p_login,
  (SELECT COUNT(*)::INT FROM channel_names_state cn WHERE LOWER(cn.owner_login)=LOWER(p_login) AND cn.channel_type_code=1 AND NOT cn.is_deleted),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=30 AND cs.to_block_number=0),
  (SELECT COUNT(*)::INT FROM connections_state cs JOIN channel_names_state cn ON LOWER(cn.owner_login)=LOWER(cs.to_login) AND cn.channel_root_block_number=cs.to_block_number AND cn.channel_root_block_hash=cs.to_block_hash WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=30 AND cn.channel_type_code=1 AND NOT cn.is_deleted),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=10),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=14 AND NOT EXISTS(SELECT 1 FROM connections_state cf WHERE LOWER(cf.login)=LOWER(p_login) AND LOWER(cf.to_login)=LOWER(cs.to_login) AND cf.rel_type=10)),
  (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=80 AND shine_can_confirm_primary(cs.login,p_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=80 AND shine_can_confirm_primary(p_login,cs.to_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=70 AND shine_can_confirm_shine(cs.login,p_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=70 AND shine_can_confirm_shine(p_login,cs.to_login)),v_now
 ON CONFLICT(login) DO UPDATE SET owned_public_channels_count=EXCLUDED.owned_public_channels_count,following_users_count=EXCLUDED.following_users_count,following_channels_count=EXCLUDED.following_channels_count,close_friends_count=EXCLUDED.close_friends_count,friends_count=EXCLUDED.friends_count,primary_confirmations_received_count=EXCLUDED.primary_confirmations_received_count,primary_confirmations_given_count=EXCLUDED.primary_confirmations_given_count,shine_confirmations_received_count=EXCLUDED.shine_confirmations_received_count,shine_confirmations_given_count=EXCLUDED.shine_confirmations_given_count,updated_at_ms=EXCLUDED.updated_at_ms;
END $$;

-- Обновить роль в существующих карточках; не переписывать исходные параметры/блоки.
UPDATE user_profile_state ups SET account_role = (
    SELECT CASE account_type WHEN 1 THEN 'primary' ELSE 'non_voting' END
      FROM account_identity_state WHERE login=LOWER(ups.login))
WHERE account_role IS DISTINCT FROM (
    SELECT CASE account_type WHEN 1 THEN 'primary' ELSE 'non_voting' END
      FROM account_identity_state WHERE login=LOWER(ups.login));
-- У аккаунтов с HEADER, но без параметров, также должна существовать карточка.
DO $$ DECLARE r RECORD; BEGIN
    FOR r IN SELECT login FROM account_identity_state i
        WHERE NOT EXISTS (SELECT 1 FROM user_profile_state p WHERE LOWER(p.login)=i.login)
    LOOP PERFORM shine_refresh_user_profile(r.login); END LOOP;
    -- Все старые участники подтверждений, в том числе с устаревшими ненулевыми счётчиками.
    FOR r IN SELECT login FROM user_stats_state
        UNION SELECT login FROM connections_state WHERE rel_type IN (70,80)
        UNION SELECT to_login FROM connections_state WHERE rel_type IN (70,80)
    LOOP PERFORM shine_refresh_user_stats(r.login); END LOOP;
END $$;
UPDATE db_schema_version SET schema_version=48,
    updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
COMMIT;
