-- v35: один полноценный статус для всех зарегистрированных в Solana.
-- Старые регистрационные сертификаты Arweave и дата исходной регистрации сохраняются.
BEGIN;

-- Сначала снимаем старое ограничение, затем переводим существующие строки.
ALTER TABLE user_identity_current
    DROP CONSTRAINT user_identity_current_registration_status_check;
UPDATE user_identity_current
   SET registration_status = 'PAID'
 WHERE registration_status IN ('PAID_DIRECT', 'PAID_UPGRADED');
ALTER TABLE user_identity_current
    ADD CONSTRAINT user_identity_current_registration_status_check
    CHECK (registration_status IN ('FREE_CERT', 'PAID'));

-- Важнее миграции существующих строк: при следующих Solana sync/upsert
-- и обычный платный, и ранее бесплатный пользователь получают тот же PAID.
CREATE OR REPLACE FUNCTION shine_sync_identity_from_solana()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE old_user user_identity_current%ROWTYPE;
BEGIN
    -- Если PostgreSQL получил старую запись из replay, она не должна затереть
    -- уже принятую более новую логическую идентичность в BEFORE INSERT.
    IF TG_OP = 'INSERT' AND EXISTS (
        SELECT 1 FROM solana_user_pda_current prior
        WHERE prior.pda_address = NEW.pda_address AND prior.record_number > NEW.record_number
    ) THEN
        RETURN NEW;
    END IF;
    SELECT * INTO old_user FROM user_identity_current
        WHERE normalized_login = NEW.normalized_login FOR UPDATE;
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

UPDATE db_schema_version
   SET schema_version=35,
       updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT)
 WHERE id=1;
COMMIT;
