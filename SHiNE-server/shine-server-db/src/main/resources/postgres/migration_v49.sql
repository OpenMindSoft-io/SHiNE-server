-- Only self-declared shining accounts may receive shine confirmations.
BEGIN;
CREATE OR REPLACE FUNCTION shine_target_accepts_shine_confirmation(p_login TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$ SELECT shine_is_shining(p_login) $$;
-- Existing signed relations stay intact; qualification is evaluated dynamically.
DO $$ DECLARE r RECORD; BEGIN
 FOR r IN SELECT login FROM user_stats_state
 UNION SELECT login FROM connections_state WHERE rel_type=70
 UNION SELECT to_login FROM connections_state WHERE rel_type=70
 LOOP PERFORM shine_refresh_user_stats(r.login); END LOOP;
END $$;
UPDATE db_schema_version SET schema_version=49, updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
COMMIT;
