-- v37: оригинальный регистр имени фиксируется при первой регистрации.
-- Нормализованное имя остаётся единственным ключом уникальности.
BEGIN;

CREATE OR REPLACE FUNCTION shine_identity_login_immutable()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND (NEW.login IS DISTINCT FROM OLD.login
        OR NEW.normalized_login IS DISTINCT FROM OLD.normalized_login) THEN
        RAISE EXCEPTION 'Registered login spelling is immutable: %', OLD.login;
    END IF;
    IF NEW.normalized_login IS DISTINCT FROM lower(btrim(NEW.login)) THEN
        RAISE EXCEPTION 'normalized_login must match registered login: %', NEW.login;
    END IF;
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_identity_login_immutable ON user_identity_current;
CREATE TRIGGER trg_identity_login_immutable
BEFORE INSERT OR UPDATE ON user_identity_current
FOR EACH ROW EXECUTE FUNCTION shine_identity_login_immutable();

-- FREE_CERT -> Solana: имя должно совпадать побайтно, включая регистр.
-- Источником имени остаётся первая регистрация, а не очередная синхронизация.
CREATE OR REPLACE FUNCTION shine_sync_identity_from_solana()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE old_user user_identity_current%ROWTYPE;
BEGIN
    IF TG_OP = 'INSERT' AND EXISTS (
        SELECT 1 FROM solana_user_pda_current prior
        WHERE prior.pda_address = NEW.pda_address AND prior.record_number > NEW.record_number
    ) THEN
        RETURN NEW;
    END IF;
    SELECT * INTO old_user FROM user_identity_current
        WHERE normalized_login = NEW.normalized_login FOR UPDATE;
    IF FOUND AND old_user.login <> NEW.login THEN
        RAISE EXCEPTION 'Registered login case mismatch: % vs %', old_user.login, NEW.login;
    END IF;
    IF FOUND AND old_user.registration_status = 'FREE_CERT' AND
        (old_user.root_key <> NEW.root_key OR old_user.client_key <> NEW.client_key OR old_user.blockchain_key <> NEW.blockchain_key) THEN
        RAISE EXCEPTION 'Free certificate keys differ from Solana upgrade for %', NEW.login;
    END IF;
    IF FOUND AND old_user.solana_pda_address IS NOT NULL AND old_user.solana_pda_address <> NEW.pda_address THEN
        RAISE EXCEPTION 'Duplicate on-chain identity for %', NEW.login;
    END IF;
    INSERT INTO user_identity_current (
        login, normalized_login, namespace, registration_source, registration_status,
        solana_pda_address, free_data_item_id, root_key, client_key, blockchain_key,
        blockchain_name, is_server, registered_at_ms, updated_at_ms)
    VALUES (NEW.login, NEW.normalized_login,
        CASE WHEN position('@' in NEW.login) > 0 THEN split_part(NEW.login,'@',2) ELSE NULL END,
        'SOLANA', 'PAID',
        NEW.pda_address, old_user.free_data_item_id, NEW.root_key, NEW.client_key,
        NEW.blockchain_key, NEW.blockchain_name, NEW.is_server,
        COALESCE(old_user.registered_at_ms, NEW.created_at_ms), NEW.updated_at_ms)
    ON CONFLICT (login) DO UPDATE SET
        registration_source='SOLANA',
        registration_status=EXCLUDED.registration_status,
        solana_pda_address=EXCLUDED.solana_pda_address,
        root_key=EXCLUDED.root_key, client_key=EXCLUDED.client_key,
        blockchain_key=EXCLUDED.blockchain_key, blockchain_name=EXCLUDED.blockchain_name,
        is_server=EXCLUDED.is_server, updated_at_ms=EXCLUDED.updated_at_ms;
    RETURN NEW;
END $$;

UPDATE db_schema_version SET schema_version = 37,
    updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
WHERE id = 1;
COMMIT;
