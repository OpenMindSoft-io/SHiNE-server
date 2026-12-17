-- v45: FREE_CERT — полноценная identity без фиктивной Solana PDA.
-- Обычные проекции и чтение blockchain выбирают ветку по user_identity_current;
-- Solana PDA остаётся источником только Solana-специфичных данных.
BEGIN;

CREATE OR REPLACE FUNCTION shine_identity_active_fork(p_login TEXT)
RETURNS INTEGER
LANGUAGE plpgsql
STABLE
AS $$
DECLARE
    v_fork INTEGER;
BEGIN
    SELECT substring(blockchain_name FROM '([0-9]{3})$')::INTEGER
      INTO v_fork
      FROM user_identity_current
     WHERE LOWER(login) = LOWER(BTRIM(p_login))
     LIMIT 1;

    IF v_fork BETWEEN 1 AND 999 THEN
        RETURN v_fork;
    END IF;

    SELECT fork_number
      INTO v_fork
      FROM blockchain_state_store
     WHERE LOWER(login) = LOWER(BTRIM(p_login))
     ORDER BY updated_at_ms DESC, fork_number DESC
     LIMIT 1;

    RETURN COALESCE(v_fork, 1);
END $$;

CREATE OR REPLACE FUNCTION shine_active_fork(p_login TEXT, p_block_number INTEGER)
RETURNS INTEGER
LANGUAGE sql
STABLE
AS $$
    SELECT shine_canonical_fork(p_login, shine_identity_active_fork(p_login), p_block_number)
$$;

CREATE OR REPLACE FUNCTION shine_channel_names_state_refresh_owner_stats()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        PERFORM shine_refresh_user_stats(OLD.owner_login);
        RETURN OLD;
    END IF;
    PERFORM shine_refresh_user_stats(NEW.owner_login);
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_channel_names_state_refresh_owner_stats ON channel_names_state;
CREATE TRIGGER trg_channel_names_state_refresh_owner_stats
AFTER INSERT OR UPDATE OF owner_login, channel_type_code, is_deleted OR DELETE
ON channel_names_state
FOR EACH ROW EXECUTE FUNCTION shine_channel_names_state_refresh_owner_stats();

-- Исправить уже записанные FREE_CERT и paid identity одним пересчётом.
SELECT shine_refresh_user_stats(login) FROM user_identity_current;

UPDATE db_schema_version
SET schema_version = 45,
    updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
WHERE id = 1;
COMMIT;
