-- v52 -> v53: preserve certificates validated against the target runtime namespace.
-- Executed inside the JDBC migration transaction (v51 -> v53 or recovery from v52).
DO $$
DECLARE
 target_namespace TEXT := current_setting('shine.protocol_namespace',true);
 legacy_namespace TEXT := current_setting('shine.legacy_namespace',true);
 bound_namespace TEXT;
BEGIN
 IF (SELECT schema_version FROM db_schema_version WHERE id=1) IS DISTINCT FROM 52 THEN
   RAISE EXCEPTION 'Expected v52';
 END IF;
 IF target_namespace IS NULL OR target_namespace = '' OR legacy_namespace IS NULL THEN
   RAISE EXCEPTION 'Protocol and legacy namespaces are required';
 END IF;
 SELECT arweave_app_tag INTO bound_namespace FROM shine_runtime_environment WHERE id=1;
 IF bound_namespace IS NOT NULL AND bound_namespace <> legacy_namespace THEN
   RAISE EXCEPTION 'Database belongs to another SHiNE environment';
 END IF;
 IF bound_namespace IS NULL AND
    (EXISTS(SELECT 1 FROM user_identity_current) OR EXISTS(SELECT 1 FROM blocks_store)
     OR EXISTS(SELECT 1 FROM solana_user_pda_current) OR EXISTS(SELECT 1 FROM shine_namespace_current)
     OR EXISTS(SELECT 1 FROM free_registration_certificate))
    AND current_setting('shine.adopt_existing_database',true) IS DISTINCT FROM 'yes' THEN
   RAISE EXCEPTION 'Unmarked populated v52 database requires explicit adoption';
 END IF;
 IF EXISTS(SELECT 1 FROM free_registration_certificate)
    AND current_setting('shine.certificates_verified',true) IS DISTINCT FROM 'yes' THEN
   RAISE EXCEPTION 'Registration certificates must be verified before namespace binding';
 END IF;
END $$;
-- Reset registration discovery only if the certificate App really changes.
UPDATE free_registration_arweave_sync_state SET last_block_height=0, updated_at_ms=0
WHERE current_setting('shine.legacy_namespace') <> current_setting('shine.protocol_namespace');
ALTER TABLE shine_runtime_environment RENAME COLUMN arweave_app_tag TO protocol_namespace;
INSERT INTO shine_runtime_environment(id, protocol_namespace)
VALUES(1,current_setting('shine.protocol_namespace'))
ON CONFLICT(id) DO UPDATE SET protocol_namespace=EXCLUDED.protocol_namespace;
UPDATE db_schema_version SET schema_version=53,updated_at_ms=(extract(epoch from clock_timestamp())*1000)::bigint WHERE id=1;
