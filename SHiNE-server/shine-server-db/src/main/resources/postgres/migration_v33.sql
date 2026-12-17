-- SHiNE DB v33: общий индекс идентичностей, namespace и сертификаты.
-- ТОЛЬКО dev/test до проверки всей серверной авторизации.
BEGIN;

CREATE TABLE user_identity_current (
    login TEXT PRIMARY KEY,
    normalized_login TEXT NOT NULL UNIQUE,
    namespace TEXT,
    registration_source TEXT NOT NULL CHECK (registration_source IN ('SOLANA', 'ARWEAVE')),
    registration_status TEXT NOT NULL CHECK (registration_status IN ('PAID_DIRECT', 'FREE_CERT', 'PAID_UPGRADED')),
    solana_pda_address TEXT UNIQUE,
    free_data_item_id TEXT UNIQUE,
    root_key TEXT NOT NULL,
    client_key TEXT NOT NULL,
    blockchain_key TEXT NOT NULL,
    blockchain_name TEXT NOT NULL,
    is_server BOOLEAN NOT NULL DEFAULT FALSE,
    registered_at_ms BIGINT NOT NULL,
    updated_at_ms BIGINT NOT NULL,
    CHECK ((registration_status = 'FREE_CERT' AND solana_pda_address IS NULL AND free_data_item_id IS NOT NULL)
        OR (registration_status <> 'FREE_CERT' AND solana_pda_address IS NOT NULL))
);
CREATE INDEX idx_user_identity_namespace ON user_identity_current(namespace);

INSERT INTO user_identity_current (
    login, normalized_login, namespace, registration_source, registration_status,
    solana_pda_address, root_key, client_key, blockchain_key, blockchain_name,
    is_server, registered_at_ms, updated_at_ms
)
SELECT login, normalized_login,
    CASE WHEN position('@' in login) > 0 THEN split_part(login, '@', 2) ELSE NULL END,
    'SOLANA', 'PAID_DIRECT', pda_address, root_key, client_key, blockchain_key,
    blockchain_name, is_server, created_at_ms, updated_at_ms
FROM solana_user_pda_current
ON CONFLICT (login) DO NOTHING;

CREATE TABLE shine_namespace_current (
    namespace TEXT PRIMARY KEY,
    pda_address TEXT NOT NULL UNIQUE,
    namespace_type SMALLINT NOT NULL CHECK(namespace_type IN (1,2)),
    min_localpart_len SMALLINT NOT NULL CHECK (min_localpart_len BETWEEN 1 AND 30),
    registration_fee_lamports NUMERIC(20,0) NOT NULL CHECK (registration_fee_lamports >= 0),
    registrar_pubkey TEXT,
    default_server_login TEXT,
    slot BIGINT NOT NULL,
    last_tx_signature TEXT NOT NULL DEFAULT '',
    raw_data_base64 TEXT NOT NULL,
    CHECK ((namespace_type = 1 AND registrar_pubkey IS NULL AND default_server_login IS NULL)
       OR (namespace_type = 2 AND registrar_pubkey IS NOT NULL AND default_server_login IS NOT NULL))
);

CREATE TABLE free_registration_certificate (
    data_item_id TEXT PRIMARY KEY,
    login TEXT NOT NULL UNIQUE REFERENCES user_identity_current(login),
    namespace TEXT NOT NULL REFERENCES shine_namespace_current(namespace),
    email_sha256 BYTEA NOT NULL UNIQUE CHECK (octet_length(email_sha256) = 32),
    inner_signature BYTEA NOT NULL CHECK (octet_length(inner_signature) = 64),
    raw_signed_data_item BYTEA NOT NULL,
    publication_status TEXT NOT NULL CHECK (publication_status IN ('TURBO_ACCEPTED','ARWEAVE_SEEN','ARWEAVE_CONFIRMED')),
    registered_at_ms BIGINT NOT NULL,
    last_seen_at_ms BIGINT NOT NULL
);
CREATE INDEX idx_free_registration_namespace ON free_registration_certificate(namespace);

-- Существующие объекты (в том числе десятки FK) должны ссылаться на логическую
-- идентичность, иначе бесплатный пользователь не сможет иметь профиль/связи/каналы.
-- Воссоздаём существующие FK с теми же ON DELETE/UPDATE и deferrable-настройками.
DO $$
DECLARE
    item RECORD;
    definition TEXT;
BEGIN
    FOR item IN SELECT c.conname, c.conrelid::regclass AS child_table,
                        pg_get_constraintdef(c.oid) AS definition
                FROM pg_constraint c
                WHERE c.contype = 'f' AND c.confrelid = 'solana_user_pda_current'::regclass
    LOOP
        definition := replace(item.definition,
            'REFERENCES solana_user_pda_current(', 'REFERENCES user_identity_current(');
        IF definition = item.definition THEN
            RAISE EXCEPTION 'Unexpected FK expression: %', item.definition;
        END IF;
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', item.child_table, item.conname);
        EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I %s', item.child_table, item.conname, definition);
    END LOOP;
END $$;

-- Любое поступившее из Solana состояние дополняет существующую идентичность.
-- Бесплатный → платный допускается ТОЛЬКО при совпадении всех публичных ключей;
-- старые on-chain key rotations разрешены, если статус уже платный.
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
        'SOLANA', CASE WHEN old_user.free_data_item_id IS NOT NULL THEN 'PAID_UPGRADED' ELSE 'PAID_DIRECT' END,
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
CREATE TRIGGER trg_sync_identity_from_solana
BEFORE INSERT OR UPDATE ON solana_user_pda_current
FOR EACH ROW EXECUTE FUNCTION shine_sync_identity_from_solana();

-- Free namespace: сервер доступа задаётся namespace, а не клиентским полем.
-- Реальный сервер должен иметь on-chain PDA и открытый адрес.
CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_for_user(p_user_login TEXT)
RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    IF p_user_login IS NULL OR btrim(p_user_login) = '' THEN RETURN; END IF;
    DELETE FROM user_access_servers_current WHERE lower(user_login) = lower(p_user_login);
    INSERT INTO user_access_servers_current (
        user_login, server_login, server_url, server_client_key, user_record_number,
        user_updated_at_ms, server_record_number, server_updated_at_ms, refreshed_at_ms)
    SELECT i.login, srv.login, srv.server_address, srv.client_key,
           COALESCE(u.record_number, 0), i.updated_at_ms,
           srv.record_number, srv.updated_at_ms,
           CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
    FROM user_identity_current i
    LEFT JOIN solana_user_pda_current u ON u.login = i.login
    LEFT JOIN shine_namespace_current ns ON ns.namespace = i.namespace
    CROSS JOIN LATERAL (
        SELECT CASE WHEN i.registration_status = 'FREE_CERT' THEN ns.default_server_login
          ELSE (SELECT value FROM jsonb_array_elements_text(
                   COALESCE(NULLIF(u.access_servers_json, ''), '[]')::jsonb)
                   WITH ORDINALITY AS a(value, position) WHERE position=1) END AS login
    ) effective
    JOIN solana_user_pda_current srv
      ON lower(srv.login) = lower(effective.login) AND srv.is_server = true
      AND btrim(coalesce(srv.server_address, '')) <> ''
    WHERE lower(i.login) = lower(p_user_login)
    ON CONFLICT (user_login, server_login) DO UPDATE SET
       server_url=EXCLUDED.server_url, server_client_key=EXCLUDED.server_client_key,
       user_record_number=EXCLUDED.user_record_number,
       user_updated_at_ms=EXCLUDED.user_updated_at_ms,
       server_record_number=EXCLUDED.server_record_number,
       server_updated_at_ms=EXCLUDED.server_updated_at_ms,
       refreshed_at_ms=EXCLUDED.refreshed_at_ms;
END $$;

CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_for_server(p_server_login TEXT)
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE u RECORD;
BEGIN
    IF p_server_login IS NULL OR btrim(p_server_login) = '' THEN RETURN; END IF;
    DELETE FROM user_access_servers_current WHERE lower(server_login) = lower(p_server_login);
    FOR u IN
        SELECT i.login FROM user_identity_current i
        LEFT JOIN solana_user_pda_current p ON p.login=i.login
        LEFT JOIN shine_namespace_current ns ON ns.namespace=i.namespace
        WHERE lower(p_server_login) = lower(
            CASE WHEN i.registration_status='FREE_CERT' THEN ns.default_server_login
              ELSE (SELECT value FROM jsonb_array_elements_text(
                COALESCE(NULLIF(p.access_servers_json,''),'[]')::jsonb)
                WITH ORDINALITY AS a(value, position) WHERE position=1) END)
    LOOP PERFORM shine_refresh_user_access_servers_for_user(u.login); END LOOP;
END $$;

CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_all()
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE u RECORD;
BEGIN
    TRUNCATE TABLE user_access_servers_current;
    FOR u IN SELECT login FROM user_identity_current LOOP
        PERFORM shine_refresh_user_access_servers_for_user(u.login);
    END LOOP;
END $$;

CREATE OR REPLACE FUNCTION shine_refresh_free_routing_from_identity()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.registration_status = 'FREE_CERT' THEN
      PERFORM shine_refresh_user_access_servers_for_user(NEW.login);
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_refresh_free_routing_from_identity
AFTER INSERT OR UPDATE ON user_identity_current
FOR EACH ROW EXECUTE FUNCTION shine_refresh_free_routing_from_identity();

UPDATE db_schema_version SET schema_version=33,
    updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT) WHERE id=1;
COMMIT;
