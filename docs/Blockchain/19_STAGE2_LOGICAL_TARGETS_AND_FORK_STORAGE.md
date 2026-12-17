# Stage 2 — logical targets and numeric fork storage

## Canonical identities

Physical fork identity is `(login, fork_number)`, where `fork_number` is strictly `1..999`. `login-NNN` is a derived presentation value only; `1000+` is invalid.

A logical external target is `(to_login, to_block_number, to_block_hash)`. `to_fork_number` remains signed historical metadata but MUST NOT participate in equality, validity, LIKE aggregation, CONNECTION identity, or fork rebinding.

## Tables

- `blocks_store`: stores `login + fork_number`; does not store `bch_name` or `to_bch_name`.
- `blockchain_state_store`: keyed by `(login,fork_number)`.
- compatibility SQL views `blocks` and `blockchain_state` derive `login-NNN` for old read/API paths; the name is not persisted.
- `reactions_state`: current actor LIKE/UNLIKE state keyed by actor login + logical target.
- `message_stats`: logical target counters. It may exist before the target block is locally available.
- `connections_state`: logical targets only.
- `message_views_state`: viewer + logical target.

## LIKE before target

A valid LIKE is projected even when the target block has not arrived. `message_stats` is created for the logical target. When the target later arrives, it reads the already existing counters by `login + blockNumber + hash`.

## Fork behaviour

The retained prefix remains in the original signed parent segments, so its CORE hash remains unchanged, so incoming social state is automatically reused. No rebind is performed.

If rollback replaces a block with the same number but a different hash, the new block has separate stats. Old stats may remain as historical/orphaned state and do not attach to the replacement.

## Atomic cleanup before replay

`REBUILDING_SERVER` is set before cleanup/replay. Cleanup is one SQL transaction:

1. collect active LIKE targets of the actor;
2. remove actor rows from `reactions_state`;
3. recount only affected LIKE counters (all/official/shining);
4. remove actor outgoing `connections_state`, refresh affected target-user/channel stats, and reset actor-derived profile/state;
5. delete physical blocks for `(login,fork_number)`;
6. delete physical blockchain state for `(login,fork_number)`;
7. commit.

Incoming `message_stats` for the user's targets are never deleted. Candidate blocks are then replayed normally. A crash leaves rotation in `REBUILDING_SERVER`, so rebuild can be retried.

## REPLY

Stage 2 does not redesign REPLY. Only the unavoidable database-column adaptation uses the logical target key after `to_bch_name` removal; no new REPLY UI/resolver/cleanup behaviour is introduced.

## EDIT

EDIT remains own-chain only. EDIT blocks disappear with their physical fork and return through replay. `edits_count` is not part of Stage 2 message aggregates.

## Database bootstrap / DB v2 marker

Stage 2 uses a new database generation explicitly marked as **`SHiNE_DB_V2`** (`database_generation=2`) in `shine_database_metadata`. Revision `29` was the historical Stage 2 baseline, not the current runtime revision.

Stage 2 is installed only on a clean PostgreSQL schema. The final schema is created directly by `schema_v1.sql`; there is no `migration_v29.sql`. Both the server bootstrapper and the SQL bootstrap script reject a non-empty/legacy database instead of modifying or migrating it.

At Stage 2 rollout, both conditions were required (historical snapshot):

- `shine_database_metadata.id=1`, `database_format='SHiNE_DB_V2'`, `database_generation=2`;
- `db_schema_version.id=1`, `schema_version=29`.

If an old SHiNE database is configured accidentally, server startup fails with an explicit legacy/non-v2 database error.
