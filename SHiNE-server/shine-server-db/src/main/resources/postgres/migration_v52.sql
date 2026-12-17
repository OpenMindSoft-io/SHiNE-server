-- Core/Data reset v51 -> v52. Executed inside the JDBC v51 -> v53 transaction.
CREATE TABLE IF NOT EXISTS shine_runtime_environment (id INTEGER PRIMARY KEY CHECK(id=1), arweave_app_tag TEXT NOT NULL);
DO $$
DECLARE
 legacy_namespace TEXT := current_setting('shine.legacy_namespace', true);
 bound_namespace TEXT;
 populated BOOLEAN;
BEGIN
 IF (SELECT schema_version FROM db_schema_version WHERE id=1) IS DISTINCT FROM 51 THEN
   RAISE EXCEPTION 'Expected v51';
 END IF;
 IF legacy_namespace IS NULL OR legacy_namespace NOT IN ('test5570','SHiNE') THEN
   RAISE EXCEPTION 'Legacy namespace is required';
 END IF;
 SELECT arweave_app_tag INTO bound_namespace FROM shine_runtime_environment WHERE id=1;
 IF bound_namespace IS NOT NULL AND bound_namespace <> legacy_namespace THEN
   RAISE EXCEPTION 'Database belongs to another SHiNE environment';
 END IF;
 SELECT EXISTS(SELECT 1 FROM user_identity_current) OR EXISTS(SELECT 1 FROM blocks_store)
 OR EXISTS(SELECT 1 FROM active_sessions) OR EXISTS(SELECT 1 FROM solana_user_pda_current)
 OR EXISTS(SELECT 1 FROM shine_namespace_current) OR EXISTS(SELECT 1 FROM free_registration_certificate)
 INTO populated;
 IF populated THEN
   IF current_setting('shine.allow_public_reset',true) IS DISTINCT FROM 'yes' THEN
     RAISE EXCEPTION 'Back up and verify the database, then set SHINE_ALLOW_PUBLIC_RESET=yes once';
   END IF;
   IF bound_namespace IS NULL AND current_setting('shine.adopt_existing_database',true) IS DISTINCT FROM 'yes' THEN
     RAISE EXCEPTION 'Unmarked populated database: explicitly audit and set server.adoptExistingDatabase=true';
   END IF;
 END IF;
 IF EXISTS(SELECT 1 FROM free_registration_certificate)
    AND current_setting('shine.certificates_verified',true) IS DISTINCT FROM 'yes' THEN
   RAISE EXCEPTION 'Registration certificates must be verified before reset';
 END IF;
 -- The new history starts at HEADER #0; rotated/forked chains require a separate migration.
 IF EXISTS(SELECT 1 FROM key_rotation_sessions WHERE status NOT IN ('COMPLETE','ABORTED'))
    OR EXISTS(SELECT 1 FROM blockchain_state_store WHERE fork_number <> 1)
    OR EXISTS(SELECT 1 FROM blockchain_fork_segments WHERE fork_number <> 1) THEN
   RAISE EXCEPTION 'Public reset does not support rotated/forked chains or unfinished key rotations';
 END IF;
 INSERT INTO shine_runtime_environment(id,arweave_app_tag)
 VALUES(1,legacy_namespace) ON CONFLICT(id) DO NOTHING;
END $$;
ALTER TABLE user_identity_current ADD COLUMN requires_header_recreation BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE user_identity_current SET requires_header_recreation=TRUE WHERE NOT is_server;
DELETE FROM active_sessions;
DELETE FROM block_publication_attempts;
DELETE FROM block_publications;
DELETE FROM canonical_rebuild_staging;
DELETE FROM key_rotation_candidate_blocks;
DELETE FROM key_rotation_rebuild_staging;
DELETE FROM arweave_block_import_queue;
UPDATE arweave_block_sync_state SET last_block_height=0,updated_at_ms=0;
DELETE FROM blocks_store;
DELETE FROM channel_read_state;
DELETE FROM connections_state;
DELETE FROM reactions_state;
DELETE FROM message_stats;
DELETE FROM message_views_state;
DELETE FROM channel_names_state;
DELETE FROM users_params;
DELETE FROM user_profile_state;
DELETE FROM user_stats_state;
DELETE FROM channel_stats_state;
DELETE FROM user_notifications_state;
DELETE FROM user_notification_seen_state;
UPDATE blockchain_state_store SET last_block_number=-1,last_block_hash=NULL,file_size_bytes=0;
ALTER TABLE blocks_store ADD COLUMN core_bytes BYTEA NOT NULL, ADD COLUMN data_bytes BYTEA NOT NULL,
 ADD COLUMN data_id BYTEA NOT NULL CHECK(octet_length(data_id)=32);
CREATE OR REPLACE VIEW blocks AS
SELECT b.login,
       b.login || '-' || lpad(b.fork_number::text,3,'0') AS bch_name,
       b.fork_number,b.block_number,b.msg_type,b.msg_sub_type,int4send(octet_length(b.core_bytes)) || b.core_bytes || b.data_bytes AS block_bytes,
       b.to_login,
       CASE WHEN b.to_login IS NOT NULL AND b.to_fork_number BETWEEN 1 AND 999
            THEN b.to_login || '-' || lpad(b.to_fork_number::text,3,'0') END AS to_bch_name,
       b.to_fork_number,b.to_block_number,b.to_block_hash,b.block_hash,b.block_signature,b.data_item_id,
       b.arweave_publish_pending,b.arweave_published_at_ms,b.arweave_root_tx_id,b.edited_by_block_number,
       b.line_code,b.prev_line_number,b.prev_line_hash,b.this_line_number
FROM blocks_store b;
ALTER TABLE blocks_store DROP COLUMN block_bytes;
-- Signed headers which are still waiting for semantic application.
CREATE TABLE pending_cores (
 core_id BYTEA PRIMARY KEY, login TEXT NOT NULL, n INTEGER NOT NULL CHECK(n>=0),
 core_hash BYTEA NOT NULL, prev_id BYTEA NOT NULL, prev_hash BYTEA NOT NULL, core_bytes BYTEA NOT NULL
);
CREATE INDEX pending_core_links ON pending_cores(login,n,prev_id,prev_hash);
-- Observe every continuous signed path. Never elect a canonical fork by arrival time.
CREATE VIEW continuous_pending_cores AS
WITH RECURSIVE linked(login,n,core_id,core_hash) AS (
 SELECT p.login,p.n,p.core_id,p.core_hash FROM pending_cores p
 LEFT JOIN blockchain_state_store s ON s.login=p.login AND s.fork_number=1
 LEFT JOIN blocks_store b ON b.login=p.login AND b.fork_number=1 AND b.block_number=s.last_block_number
 WHERE (p.n=0 AND COALESCE(s.last_block_number,-1)=-1)
    OR (p.n=s.last_block_number+1 AND p.prev_id=b.data_item_id AND p.prev_hash=b.block_hash)
 UNION ALL
 SELECT p.login,p.n,p.core_id,p.core_hash FROM linked l JOIN pending_cores p
   ON p.login=l.login AND p.n=l.n+1 AND p.prev_id=l.core_id AND p.prev_hash=l.core_hash
) SELECT * FROM linked;
CREATE FUNCTION shine_finish_header() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 DELETE FROM pending_cores WHERE core_id=NEW.data_item_id;
 IF NEW.block_number=0 AND NEW.msg_type=0 AND NEW.msg_sub_type=0 THEN
   UPDATE user_identity_current SET requires_header_recreation=false WHERE normalized_login=lower(NEW.login) AND requires_header_recreation;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER shine_finish_header_ai AFTER INSERT ON blocks_store FOR EACH ROW EXECUTE FUNCTION shine_finish_header();
CREATE TABLE core_downloads (
 id TEXT PRIMARY KEY, height BIGINT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
 due_ms BIGINT NOT NULL DEFAULT 0, data_id BYTEA,
 status TEXT NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','UNAVAILABLE')),
 last_error TEXT
);
CREATE INDEX core_downloads_due ON core_downloads(due_ms) WHERE status='PENDING';
UPDATE db_schema_version SET schema_version=52,updated_at_ms=(extract(epoch from clock_timestamp())*1000)::bigint WHERE id=1;
