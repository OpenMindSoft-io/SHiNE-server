-- Только на отдельной тестовой БД после миграции 51: psql -v ON_ERROR_STOP=1 -f account_types_v51.sql
BEGIN;
SET LOCAL search_path TO pg_temp, public;
CREATE TEMP TABLE account_identity_state(login TEXT PRIMARY KEY,account_type SMALLINT);
CREATE TEMP TABLE user_profile_state (LIKE public.user_profile_state INCLUDING ALL);
CREATE TEMP TABLE users_params(login TEXT,param TEXT,value TEXT,time_ms BIGINT);
INSERT INTO account_identity_state VALUES ('p',1),('p2',1),('alt',0),('org',2),('bot',3),('ai',4);
INSERT INTO users_params SELECT login,'shine','shining',1 FROM account_identity_state;
SELECT shine_refresh_user_profile(login) FROM account_identity_state;
DO $$ DECLARE a RECORD; b RECORD; k INTEGER; BEGIN
 FOR a IN SELECT * FROM account_identity_state LOOP
  IF shine_is_primary(a.login) IS DISTINCT FROM (a.account_type=1) THEN RAISE EXCEPTION 'Primary %',a.login; END IF;
  IF shine_counts_total_like(a.login) IS DISTINCT FROM (a.account_type IN (0,1)) THEN RAISE EXCEPTION 'Like %',a.login; END IF;
  IF shine_can_declare_shine(a.login) IS DISTINCT FROM (a.account_type IN (0,1,2)) THEN RAISE EXCEPTION 'Shine %',a.login; END IF;
  IF shine_is_shining(a.login) IS DISTINCT FROM (a.account_type IN (0,1,2)) THEN RAISE EXCEPTION 'Shine profile %',a.login; END IF;
  FOR b IN SELECT * FROM account_identity_state LOOP
   IF shine_can_confirm_primary(a.login,b.login) IS DISTINCT FROM (a.login<>b.login AND a.account_type=1 AND b.account_type IN (1,2)) THEN RAISE EXCEPTION 'Official % %',a.login,b.login; END IF;
   IF shine_can_confirm_shine(a.login,b.login) IS DISTINCT FROM (a.login<>b.login AND a.account_type=1 AND b.account_type IN (0,1,2)) THEN RAISE EXCEPTION 'Shining % %',a.login,b.login; END IF;
   FOREACH k IN ARRAY ARRAY[40,50,52,54] LOOP
    IF shine_can_personal_relation(a.login,b.login,k) IS DISTINCT FROM (a.account_type=1 AND b.account_type=1) THEN RAISE EXCEPTION 'Family % %',a.login,b.login; END IF;
   END LOOP;
   FOREACH k IN ARRAY ARRAY[10,14,60] LOOP
    IF shine_can_personal_relation(a.login,b.login,k) IS DISTINCT FROM (a.account_type IN (0,1) AND b.account_type IN (0,1)) THEN RAISE EXCEPTION 'Friend % %',a.login,b.login; END IF;
   END LOOP;
  END LOOP;
 END LOOP;
 IF shine_can_declare_shine('missing') OR shine_can_confirm_primary('p','missing') OR shine_can_personal_relation('p','missing',40) THEN RAISE EXCEPTION 'Unknown account type'; END IF;
END $$;
ROLLBACK;
