-- v26: серверная state machine смены ключей пользователя.
--
-- Важно:
-- - rotation_status / rotation_session_id являются ЛОКАЛЬНЫМ runtime-состоянием сервера,
--   а не полями Solana PDA;
-- - Solana sync не должен перезаписывать эти колонки при upsert PDA;
-- - приватные ключи здесь никогда не хранятся, только публичные ключи ротации.

ALTER TABLE solana_user_pda_current
    ADD COLUMN IF NOT EXISTS rotation_status TEXT NOT NULL DEFAULT 'NONE';

ALTER TABLE solana_user_pda_current
    ADD COLUMN IF NOT EXISTS rotation_session_id BIGINT;

ALTER TABLE solana_user_pda_current
    DROP CONSTRAINT IF EXISTS chk_solana_user_pda_current_rotation_status;

ALTER TABLE solana_user_pda_current
    ADD CONSTRAINT chk_solana_user_pda_current_rotation_status CHECK (
        rotation_status IN (
            'NONE',
            'COPYING_CHAIN',
            'CHAIN_READY',
            'ROTATING_PDA',
            'PDA_ROTATED',
            'REBUILDING_SERVER',
            'WALLET_MIGRATION',
            'MESSAGE_MIGRATION',
            'FINALIZING'
        )
    );

CREATE INDEX IF NOT EXISTS idx_solana_user_pda_current_rotation_active
    ON solana_user_pda_current(rotation_status)
    WHERE rotation_status <> 'NONE';

CREATE TABLE IF NOT EXISTS key_rotation_sessions (
    id                         BIGSERIAL PRIMARY KEY,
    login                      TEXT NOT NULL REFERENCES solana_user_pda_current(login) ON DELETE CASCADE,
    status                     TEXT NOT NULL CHECK (
        status IN (
            'COPYING_CHAIN',
            'CHAIN_READY',
            'ROTATING_PDA',
            'PDA_ROTATED',
            'REBUILDING_SERVER',
            'WALLET_MIGRATION',
            'MESSAGE_MIGRATION',
            'FINALIZING',
            'COMPLETE',
            'ABORTED'
        )
    ),

    source_blockchain_name     TEXT NOT NULL,
    candidate_blockchain_name  TEXT NOT NULL,

    old_root_key               TEXT NOT NULL,
    old_blockchain_key         TEXT NOT NULL,
    old_client_key             TEXT NOT NULL,
    new_root_key               TEXT NOT NULL,
    new_blockchain_key         TEXT NOT NULL,
    new_client_key             TEXT NOT NULL,

    fork_from_block            INTEGER NOT NULL CHECK (fork_from_block >= 0),
    fork_from_hash             BYTEA NOT NULL CHECK (octet_length(fork_from_hash) = 32),
    source_tip_block           INTEGER NOT NULL CHECK (source_tip_block >= 0),
    source_tip_hash            BYTEA NOT NULL CHECK (octet_length(source_tip_hash) = 32),

    reason_code                SMALLINT NOT NULL CHECK (reason_code BETWEEN 1 AND 4),
    comment                    TEXT NOT NULL DEFAULT '' CHECK (octet_length(convert_to(comment, 'UTF8')) <= 1024),

    progress_current           INTEGER NOT NULL DEFAULT 0 CHECK (progress_current >= 0),
    progress_total             INTEGER NOT NULL DEFAULT 0 CHECK (progress_total >= 0),

    pda_rotation_signature     TEXT,

    wallet_migration_status    TEXT NOT NULL DEFAULT 'PENDING' CHECK (
        wallet_migration_status IN ('PENDING', 'COMPLETE', 'SKIPPED', 'NOT_IMPLEMENTED')
    ),
    message_migration_status   TEXT NOT NULL DEFAULT 'PENDING' CHECK (
        message_migration_status IN ('PENDING', 'COMPLETE', 'SKIPPED', 'NOT_IMPLEMENTED')
    ),

    last_error                 TEXT,
    last_error_at_ms           BIGINT,
    retry_count                INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),

    created_at_ms              BIGINT NOT NULL,
    updated_at_ms              BIGINT NOT NULL,
    completed_at_ms            BIGINT,
    aborted_at_ms              BIGINT,

    CHECK (progress_current <= progress_total),
    CHECK (fork_from_block <= source_tip_block)
);

-- У одного login одновременно может существовать только одна незавершённая ротация.
CREATE UNIQUE INDEX IF NOT EXISTS uq_key_rotation_sessions_active_login
    ON key_rotation_sessions(login)
    WHERE status NOT IN ('COMPLETE', 'ABORTED');

CREATE INDEX IF NOT EXISTS idx_key_rotation_sessions_login_created
    ON key_rotation_sessions(login, created_at_ms DESC);

CREATE INDEX IF NOT EXISTS idx_key_rotation_sessions_status
    ON key_rotation_sessions(status);

-- Быстрый указатель из текущего пользователя на активную/последнюю runtime-сессию.
-- FK добавляется после создания key_rotation_sessions, чтобы не создавать циклический DDL порядок.
ALTER TABLE solana_user_pda_current
    DROP CONSTRAINT IF EXISTS fk_solana_user_pda_current_rotation_session;

ALTER TABLE solana_user_pda_current
    ADD CONSTRAINT fk_solana_user_pda_current_rotation_session
        FOREIGN KEY (rotation_session_id)
        REFERENCES key_rotation_sessions(id)
        ON DELETE SET NULL;

UPDATE db_schema_version
SET schema_version = 26,
    updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
WHERE id = 1;
