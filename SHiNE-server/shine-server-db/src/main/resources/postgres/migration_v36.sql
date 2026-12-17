-- v36: регистрационная запись хранит исходный регистр; все ссылки FK
-- приводятся к её точному login. Исторические строки не мигрируются.
-- На новой базе исходные имена PDA/сертификатов и FK согласованы.
BEGIN;

CREATE OR REPLACE FUNCTION shine_canonicalize_identity_fk_login()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    field_name TEXT := TG_ARGV[0];
    requested_login TEXT;
    canonical_login TEXT;
BEGIN
    requested_login := to_jsonb(NEW)->>field_name;
    IF requested_login IS NULL OR btrim(requested_login) = '' THEN
        RETURN NEW;
    END IF;
    SELECT i.login INTO canonical_login
      FROM user_identity_current i
     WHERE i.normalized_login = lower(btrim(requested_login))
     LIMIT 1;
    IF canonical_login IS NOT NULL THEN
        -- Меняем только проекцию/связь в SQL, никогда не байты подписанного блока.
        NEW := jsonb_populate_record(NEW, jsonb_build_object(field_name, canonical_login));
    END IF;
    RETURN NEW;
END $$;

DO $$
DECLARE
  tab_name TEXT;
  col_name TEXT;
  spec TEXT;
  trigger_name TEXT;
BEGIN
  FOREACH spec IN ARRAY ARRAY[
    'user_access_servers_current:user_login',
    'user_access_servers_current:server_login',
    'active_sessions:login',
    'esp_pairing_settings:login',
    'esp_pairing_requests:login',
    'users_params:login',
    'user_settings:login',
    'channel_read_state:viewer_login',
    'test_free_avatar_uploads:login',
    -- blockchain_state — compatibility view; trigger может существовать
    -- только на физической таблице хранения.
    'blockchain_state_store:login',
    'user_stats_state:login',
    'user_push_tokens:login',
    'key_rotation_sessions:login'
  ] LOOP
    tab_name := split_part(spec, ':', 1);
    col_name := split_part(spec, ':', 2);
    -- Чистая база может не содержать таблицы старых опциональных модулей.
    IF to_regclass('public.' || tab_name) IS NULL THEN
      CONTINUE;
    END IF;
    trigger_name := 'trg_canonical_identity_' || tab_name || '_' || col_name;
    EXECUTE format('DROP TRIGGER IF EXISTS %I ON %I', trigger_name, tab_name);
    EXECUTE format(
      'CREATE TRIGGER %I BEFORE INSERT OR UPDATE OF %I ON %I FOR EACH ROW EXECUTE FUNCTION shine_canonicalize_identity_fk_login(%L)',
      trigger_name, col_name, tab_name, col_name
    );
  END LOOP;
END $$;

UPDATE db_schema_version SET schema_version = 36,
  updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
WHERE id = 1;
COMMIT;
