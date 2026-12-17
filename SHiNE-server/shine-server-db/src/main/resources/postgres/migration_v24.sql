-- Frame v1 intentionally has no backward compatibility with the old signed block format.
-- Refuse to migrate a populated blockchain database: test/dev data must be reset first.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM blocks LIMIT 1)
       OR EXISTS (SELECT 1 FROM blockchain_state WHERE last_block_number >= 0 LIMIT 1) THEN
        RAISE EXCEPTION 'migration_v24 requires an empty blockchain database; reset test/dev blockchain data before upgrading';
    END IF;
END $$;

-- Старый SHINE-ARCHIVE v1 больше не используется.
DROP TABLE IF EXISTS archive_publish_job_chain CASCADE;
DROP TABLE IF EXISTS archive_publish_job CASCADE;
DROP TABLE IF EXISTS archive_chain_cursor CASCADE;
DROP TABLE IF EXISTS archive_blockchain_location CASCADE;

-- SHiNE Frame v1 / ANS-104 DataItem storage. No legacy .bch files are required.
ALTER TABLE blocks
    ADD COLUMN IF NOT EXISTS data_item_id BYTEA;
ALTER TABLE blocks
    ADD COLUMN IF NOT EXISTS arweave_publish_pending BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE blocks
    ADD COLUMN IF NOT EXISTS arweave_published_at_ms BIGINT;
ALTER TABLE blocks
    ADD COLUMN IF NOT EXISTS arweave_root_tx_id TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS uq_blocks_data_item_id
    ON blocks(data_item_id)
    WHERE data_item_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_blocks_arweave_publish_pending
    ON blocks(block_number)
    WHERE arweave_publish_pending = TRUE;

CREATE TABLE IF NOT EXISTS arweave_block_sync_state (
    id                 SMALLINT PRIMARY KEY CHECK (id = 1),
    last_block_height  BIGINT NOT NULL DEFAULT 0,
    updated_at_ms      BIGINT NOT NULL DEFAULT 0
);
INSERT INTO arweave_block_sync_state(id,last_block_height,updated_at_ms)
VALUES(1,0,0) ON CONFLICT(id) DO NOTHING;

CREATE TABLE IF NOT EXISTS arweave_block_import_queue (
    data_item_id      BYTEA PRIMARY KEY,
    root_tx_id        TEXT NOT NULL,
    block_height      BIGINT NOT NULL,
    raw_data_item     BYTEA NOT NULL,
    status            TEXT NOT NULL,
    last_error        TEXT NOT NULL DEFAULT '',
    first_seen_at_ms  BIGINT NOT NULL,
    updated_at_ms     BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_arweave_block_import_queue_pending
    ON arweave_block_import_queue(block_height,first_seen_at_ms)
    WHERE status='PENDING';

UPDATE db_schema_version SET schema_version=24, updated_at_ms=CAST(EXTRACT(EPOCH FROM clock_timestamp())*1000 AS BIGINT) WHERE id=1;
