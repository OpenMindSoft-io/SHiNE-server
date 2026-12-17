-- Запускать psql -v ON_ERROR_STOP=1 -f <этот файл> на отдельной тестовой БД после миграции 49.
-- Фикстуры временные; проверяются действующие SQL-функции, изменения откатываются.
BEGIN;
SET LOCAL search_path TO pg_temp, public;
CREATE TEMP TABLE account_identity_state(login TEXT PRIMARY KEY,account_type SMALLINT);
CREATE TEMP TABLE user_profile_state (LIKE public.user_profile_state INCLUDING ALL);
CREATE TEMP TABLE user_stats_state (LIKE public.user_stats_state INCLUDING ALL);
CREATE TEMP TABLE user_identity_current(login TEXT PRIMARY KEY,normalized_login TEXT UNIQUE);
CREATE TEMP TABLE users_params(login TEXT,param TEXT,value TEXT,time_ms BIGINT);
CREATE TEMP TABLE connections_state(login TEXT,rel_type INTEGER,to_login TEXT,to_block_number INTEGER,to_block_hash BYTEA);
CREATE TEMP TABLE channel_names_state(owner_login TEXT,channel_type_code INTEGER,is_deleted BOOLEAN,channel_root_block_number INTEGER,channel_root_block_hash BYTEA);
INSERT INTO account_identity_state VALUES ('alice@free',1),('bob@free',1),('alt@free',0),('optout@free',1);
INSERT INTO user_identity_current SELECT login,lower(login) FROM account_identity_state;
INSERT INTO user_identity_current VALUES ('legacy@free','legacy@free');
INSERT INTO users_params VALUES ('alice@free','shine','shining',1),('alt@free','shine','shining',1),('legacy@free','account_role','primary',1),('optout@free','shine','not_interested',1);
SELECT shine_refresh_user_profile(login) FROM user_identity_current;
DO $$ BEGIN
 IF NOT shine_can_confirm_primary('ALICE@FREE','bob@free') OR shine_can_confirm_shine('alice@free','bob@free') THEN RAISE EXCEPTION 'Primary pair rejected'; END IF;
 IF shine_can_confirm_primary('alice@free','alt@free') OR shine_can_confirm_primary('alt@free','alice@free') OR shine_can_confirm_primary('legacy@free','alice@free') OR shine_can_confirm_primary('alice@free','legacy@free') OR shine_can_confirm_primary('alice@free','missing@free') OR shine_can_confirm_primary('alice@free','ALICE@FREE') THEN RAISE EXCEPTION 'Invalid primary pair accepted'; END IF;
 IF NOT shine_can_confirm_shine('alice@free','alt@free') OR shine_can_confirm_shine('alt@free','alice@free') OR shine_can_confirm_shine('bob@free','alice@free') OR shine_can_confirm_shine('alice@free','optout@free') OR shine_can_confirm_shine('alice@free','ALICE@FREE') THEN RAISE EXCEPTION 'Invalid shine pair accepted'; END IF;
 IF (SELECT account_role FROM user_profile_state WHERE login='legacy@free') IS NOT NULL THEN RAISE EXCEPTION 'Legacy role leaked into profile'; END IF;
END $$;
INSERT INTO connections_state(login,rel_type,to_login,to_block_number,to_block_hash) VALUES
 ('alice@free',80,'bob@free',0,'\x00'),('alice@free',70,'bob@free',0,'\x00'),
 ('alice@free',80,'alt@free',0,'\x00'),('alice@free',70,'alt@free',0,'\x00'),
 ('alt@free',80,'bob@free',0,'\x00'),('alt@free',70,'bob@free',0,'\x00'),
 ('legacy@free',80,'bob@free',0,'\x00'),('alice@free',80,'alice@free',0,'\x00');
SELECT shine_refresh_user_stats(login) FROM user_identity_current;
SELECT shine_refresh_user_stats('missing@free');
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='bob@free' AND primary_confirmations_received_count=1 AND shine_confirmations_received_count=0) THEN RAISE EXCEPTION 'Wrong Bob counters'; END IF;
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='alice@free' AND primary_confirmations_given_count=1 AND shine_confirmations_given_count=1 AND primary_confirmations_received_count=0) THEN RAISE EXCEPTION 'Wrong Alice counters'; END IF;
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='alt@free' AND primary_confirmations_received_count=0 AND primary_confirmations_given_count=0 AND shine_confirmations_received_count=1 AND shine_confirmations_given_count=0) THEN RAISE EXCEPTION 'Alternative counters incorrect'; END IF;
 IF (SELECT COUNT(*) FROM connections_state)<>8 THEN RAISE EXCEPTION 'Raw history changed'; END IF;
END $$;
-- Existing declarations must become inactive when either end stops shining,
-- and become effective again without writing a new connection block.
UPDATE user_profile_state SET shine_status='shining' WHERE login='bob@free';
SELECT shine_refresh_related_user_stats('bob@free');
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='alice@free' AND shine_confirmations_given_count=2) THEN RAISE EXCEPTION 'Bob opt-in did not activate old relation'; END IF;
END $$;
UPDATE user_profile_state SET shine_status='unknown' WHERE login='alice@free';
SELECT shine_refresh_related_user_stats('alice@free');
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM user_stats_state WHERE login IN ('bob@free','alt@free') AND shine_confirmations_received_count<>0) THEN RAISE EXCEPTION 'Actor opt-out failed'; END IF;
END $$;
UPDATE user_profile_state SET shine_status='shining' WHERE login='alice@free';
SELECT shine_refresh_related_user_stats('alice@free');
UPDATE user_profile_state SET shine_status='unknown' WHERE login='alt@free';
SELECT shine_refresh_related_user_stats('alt@free');
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='alice@free' AND shine_confirmations_given_count=1) THEN RAISE EXCEPTION 'Target opt-out failed'; END IF;
END $$;
UPDATE user_profile_state SET shine_status='shining' WHERE login='alt@free';
SELECT shine_refresh_related_user_stats('alt@free');
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM user_stats_state WHERE login='alice@free' AND shine_confirmations_given_count=2) THEN RAISE EXCEPTION 'Target opt-in failed'; END IF;
 IF (SELECT COUNT(*) FROM connections_state)<>8 THEN RAISE EXCEPTION 'Raw history changed'; END IF;
END $$;
ROLLBACK;
