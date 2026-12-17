-- Пять неизменяемых типов HEADER 1.0; исходные подписанные блоки не меняются.
BEGIN;
ALTER TABLE blocks_store DROP CONSTRAINT chk_header_identity;
ALTER TABLE blocks_store ADD CONSTRAINT chk_header_identity CHECK (
    (header_account_type IS NULL AND header_previous_accounts IS NULL) OR
    (block_number=0 AND msg_type=0 AND msg_sub_type=0
     AND header_account_type IS NOT NULL AND header_account_type IN (0,1,2,3,4)
     AND header_previous_accounts IS NOT NULL AND cardinality(header_previous_accounts)<=10
     AND (header_account_type=1 OR cardinality(header_previous_accounts)=0)));
CREATE OR REPLACE FUNCTION shine_target_accepts_primary_confirmation(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
 SELECT EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_login) AND account_type IN (1,2))
$$;
CREATE OR REPLACE FUNCTION shine_target_accepts_shine_confirmation(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
 SELECT shine_is_shining(p_login) AND EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_login) AND account_type IN (0,1,2))
$$;
CREATE FUNCTION shine_can_declare_shine(p_login TEXT) RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
 SELECT EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_login) AND account_type IN (0,1,2))
$$;
CREATE FUNCTION shine_can_personal_relation(p_actor TEXT,p_target TEXT,p_rel INTEGER)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
 SELECT CASE WHEN p_rel IN (40,50,52,54) THEN shine_is_primary(p_actor) AND shine_is_primary(p_target)
 WHEN p_rel IN (10,14,60) THEN EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_actor) AND account_type IN (0,1))
 AND EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_target) AND account_type IN (0,1))
 ELSE TRUE END
$$;
-- Динамическая проекция позволяет импортировать блоки в любом порядке.
CREATE VIEW effective_connections_state AS SELECT cs.* FROM connections_state cs
 WHERE shine_can_personal_relation(cs.login,cs.to_login,cs.rel_type)
 AND CASE cs.rel_type WHEN 70 THEN shine_can_confirm_shine(cs.login,cs.to_login)
 WHEN 80 THEN shine_can_confirm_primary(cs.login,cs.to_login) ELSE TRUE END;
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

    SELECT CASE account_type WHEN 0 THEN 'non_voting' WHEN 1 THEN 'primary' WHEN 2 THEN 'organization' WHEN 3 THEN 'bot' WHEN 4 THEN 'ai' END
      INTO v_account_role FROM account_identity_state WHERE login = LOWER(p_login);

    v_shine := LOWER(BTRIM(COALESCE(v_shine, '')));
    IF v_shine = 'yes' THEN v_shine := 'shining'; END IF; -- legacy compatibility
    IF v_account_role IS NULL OR v_account_role IN ('bot','ai') OR v_shine NOT IN ('shining', 'unknown', 'not_interested') THEN v_shine := NULL; END IF;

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
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM effective_connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=30 AND cs.to_block_number=0),
  (SELECT COUNT(*)::INT FROM effective_connections_state cs JOIN channel_names_state cn ON LOWER(cn.owner_login)=LOWER(cs.to_login) AND cn.channel_root_block_number=cs.to_block_number AND cn.channel_root_block_hash=cs.to_block_hash WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=30 AND cn.channel_type_code=1 AND NOT cn.is_deleted),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM effective_connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=10),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM effective_connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=14 AND NOT EXISTS(SELECT 1 FROM effective_connections_state cf WHERE LOWER(cf.login)=LOWER(p_login) AND LOWER(cf.to_login)=LOWER(cs.to_login) AND cf.rel_type=10)),
  (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM effective_connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=80 AND shine_can_confirm_primary(cs.login,p_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM effective_connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=80 AND shine_can_confirm_primary(p_login,cs.to_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.login))::INT FROM effective_connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type=70 AND shine_can_confirm_shine(cs.login,p_login)),
  (SELECT COUNT(DISTINCT LOWER(cs.to_login))::INT FROM effective_connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type=70 AND shine_can_confirm_shine(p_login,cs.to_login)),v_now
 ON CONFLICT(login) DO UPDATE SET owned_public_channels_count=EXCLUDED.owned_public_channels_count,following_users_count=EXCLUDED.following_users_count,following_channels_count=EXCLUDED.following_channels_count,close_friends_count=EXCLUDED.close_friends_count,friends_count=EXCLUDED.friends_count,primary_confirmations_received_count=EXCLUDED.primary_confirmations_received_count,primary_confirmations_given_count=EXCLUDED.primary_confirmations_given_count,shine_confirmations_received_count=EXCLUDED.shine_confirmations_received_count,shine_confirmations_given_count=EXCLUDED.shine_confirmations_given_count,updated_at_ms=EXCLUDED.updated_at_ms;
END $$;


CREATE OR REPLACE FUNCTION shine_refresh_related_user_stats(p_login TEXT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE r RECORD;
BEGIN
    PERFORM shine_refresh_user_stats(p_login);
    FOR r IN
        SELECT DISTINCT x.login FROM (
            SELECT cs.login FROM connections_state cs WHERE LOWER(cs.to_login)=LOWER(p_login) AND cs.rel_type IN (10,14,40,50,52,54,60,70,80)
            UNION
            SELECT cs.to_login AS login FROM connections_state cs WHERE LOWER(cs.login)=LOWER(p_login) AND cs.rel_type IN (10,14,40,50,52,54,60,70,80)
        ) x
    LOOP
        PERFORM shine_refresh_user_stats(r.login);
    END LOOP;
END;
$$;

-- Технические аккаунты не входят даже в общий счётчик лайков. Исторический
-- общий счётчик личных и неизвестных legacy аккаунтов сохранён.
CREATE FUNCTION shine_counts_total_like(p_login TEXT) RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
 SELECT NOT EXISTS (SELECT 1 FROM account_identity_state WHERE login=LOWER(p_login) AND account_type IN (2,3,4))
$$;
CREATE OR REPLACE FUNCTION shine_refresh_message_qualified_likes_for_actor(p_login TEXT) RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE r RECORD;
BEGIN
 FOR r IN SELECT DISTINCT to_login,to_block_number,to_block_hash FROM reactions_state WHERE LOWER(from_login)=LOWER(p_login) AND reaction_type=1 AND last_sub_type=1 LOOP
  UPDATE message_stats ms SET
   likes_count=(SELECT COUNT(*)::INT FROM reactions_state x WHERE x.reaction_type=1 AND x.last_sub_type=1 AND x.to_login=r.to_login AND x.to_block_number=r.to_block_number AND x.to_block_hash=r.to_block_hash AND shine_counts_total_like(x.from_login)),
   primary_likes_count=(SELECT COUNT(*)::INT FROM reactions_state x WHERE x.reaction_type=1 AND x.last_sub_type=1 AND x.to_login=r.to_login AND x.to_block_number=r.to_block_number AND x.to_block_hash=r.to_block_hash AND shine_is_primary(x.from_login)),
   shining_likes_count=(SELECT COUNT(*)::INT FROM reactions_state x WHERE x.reaction_type=1 AND x.last_sub_type=1 AND x.to_login=r.to_login AND x.to_block_number=r.to_block_number AND x.to_block_hash=r.to_block_hash AND shine_is_primary(x.from_login) AND shine_is_shining(x.from_login))
  WHERE ms.to_login=r.to_login AND ms.to_block_number=r.to_block_number AND ms.to_block_hash=r.to_block_hash;
 END LOOP;
END $$;

CREATE OR REPLACE FUNCTION shine_blocks_message_stats_like_ai() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE previous_sub_type INTEGER;
BEGIN
 IF NEW.msg_type<>2 OR NEW.msg_sub_type NOT IN (1,2) THEN RETURN NEW; END IF;
 IF NEW.to_login IS NULL OR NEW.to_block_number IS NULL OR NEW.to_block_hash IS NULL THEN RETURN NEW; END IF;
 INSERT INTO message_stats(to_login,to_block_number,to_block_hash) VALUES(lower(NEW.to_login),NEW.to_block_number,NEW.to_block_hash)
 ON CONFLICT(to_login,to_block_number,to_block_hash) DO NOTHING;
 SELECT last_sub_type INTO previous_sub_type FROM reactions_state WHERE from_login=lower(NEW.login) AND reaction_type=1 AND to_login=lower(NEW.to_login) AND to_block_number=NEW.to_block_number AND to_block_hash=NEW.to_block_hash LIMIT 1;
 IF NEW.msg_sub_type=1 AND previous_sub_type IS DISTINCT FROM 1 THEN
   UPDATE message_stats SET likes_count=likes_count+CASE WHEN shine_counts_total_like(NEW.login) THEN 1 ELSE 0 END,
     primary_likes_count=primary_likes_count+CASE WHEN shine_is_primary(NEW.login) THEN 1 ELSE 0 END,
     shining_likes_count=shining_likes_count+CASE WHEN shine_is_primary(NEW.login) AND shine_is_shining(NEW.login) THEN 1 ELSE 0 END
   WHERE to_login=lower(NEW.to_login) AND to_block_number=NEW.to_block_number AND to_block_hash=NEW.to_block_hash;
 ELSIF NEW.msg_sub_type=2 AND previous_sub_type=1 THEN
   UPDATE message_stats SET likes_count=GREATEST(0,likes_count-CASE WHEN shine_counts_total_like(NEW.login) THEN 1 ELSE 0 END),
     primary_likes_count=GREATEST(0,primary_likes_count-CASE WHEN shine_is_primary(NEW.login) THEN 1 ELSE 0 END),
     shining_likes_count=GREATEST(0,shining_likes_count-CASE WHEN shine_is_primary(NEW.login) AND shine_is_shining(NEW.login) THEN 1 ELSE 0 END)
   WHERE to_login=lower(NEW.to_login) AND to_block_number=NEW.to_block_number AND to_block_hash=NEW.to_block_hash;
 END IF;
 INSERT INTO reactions_state(from_login,reaction_type,to_login,to_block_number,to_block_hash,last_sub_type)
 VALUES(lower(NEW.login),1,lower(NEW.to_login),NEW.to_block_number,NEW.to_block_hash,NEW.msg_sub_type)
 ON CONFLICT(from_login,reaction_type,to_login,to_block_number,to_block_hash) DO UPDATE SET last_sub_type=EXCLUDED.last_sub_type;
 RETURN NEW;
END $$;

UPDATE message_stats ms SET likes_count=(SELECT COUNT(*)::INT FROM reactions_state r
 WHERE r.reaction_type=1 AND r.last_sub_type=1 AND r.to_login=ms.to_login AND r.to_block_number=ms.to_block_number AND r.to_block_hash=ms.to_block_hash AND shine_counts_total_like(r.from_login));
-- Пересчёт производных карточек и счётчиков.
DO $$ DECLARE r RECORD; BEGIN
 FOR r IN SELECT login FROM user_profile_state
 UNION ALL SELECT i.login FROM account_identity_state i
 WHERE NOT EXISTS (SELECT 1 FROM user_profile_state p WHERE LOWER(p.login)=i.login)
 LOOP PERFORM shine_refresh_user_profile(r.login); END LOOP;
 FOR r IN SELECT login FROM user_stats_state UNION SELECT login FROM connections_state UNION SELECT to_login FROM connections_state
 LOOP PERFORM shine_refresh_user_stats(r.login); END LOOP;
END $$;
UPDATE db_schema_version SET schema_version=51, updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
COMMIT;
