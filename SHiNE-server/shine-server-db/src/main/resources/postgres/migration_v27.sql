BEGIN;

CREATE TABLE IF NOT EXISTS key_rotation_candidate_blocks (
    id                         BIGSERIAL PRIMARY KEY,
    rotation_session_id        BIGINT NOT NULL REFERENCES key_rotation_sessions(id) ON DELETE CASCADE,
    login                      TEXT NOT NULL,
    candidate_blockchain_name  TEXT NOT NULL,
    block_number               INTEGER NOT NULL CHECK (block_number >= 0),
    block_hash                 BYTEA NOT NULL CHECK (octet_length(block_hash) = 32),
    data_item_id               BYTEA NOT NULL CHECK (octet_length(data_item_id) = 32),
    block_bytes                BYTEA NOT NULL,
    arweave_publish_pending    BOOLEAN NOT NULL DEFAULT TRUE,
    arweave_published_at_ms    BIGINT,
    created_at_ms              BIGINT NOT NULL,
    UNIQUE (rotation_session_id, block_number),
    UNIQUE (rotation_session_id, data_item_id)
);

CREATE INDEX IF NOT EXISTS idx_key_rotation_candidate_blocks_pending
    ON key_rotation_candidate_blocks(id)
    WHERE arweave_publish_pending = TRUE;

CREATE INDEX IF NOT EXISTS idx_key_rotation_candidate_blocks_session
    ON key_rotation_candidate_blocks(rotation_session_id, block_number);

UPDATE db_schema_version
SET schema_version = 27,
    updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
WHERE id = 1;

COMMIT;
