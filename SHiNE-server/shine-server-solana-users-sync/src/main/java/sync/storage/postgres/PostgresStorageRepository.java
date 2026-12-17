package sync.storage.postgres;

import sync.util.Base58Util;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sync.codec.ShineUsersCodec;

import java.sql.*;
import java.util.*;
import java.util.Locale;

public final class PostgresStorageRepository
        implements AutoCloseable {

    private static final Logger log =
            LoggerFactory.getLogger(
                    PostgresStorageRepository.class
            );

    private final String databaseUrl;
    private final String databaseUser;
    private final String databasePassword;
    private final ObjectMapper mapper;

    public PostgresStorageRepository(
            String databaseUrl,
            String databaseUser,
            String databasePassword,
            ObjectMapper mapper
    ) throws Exception {

        this.databaseUrl =
                databaseUrl;
        this.databaseUser =
                databaseUser;
        this.databasePassword =
                databasePassword;
        this.mapper =
                mapper;

        migrate();

        log.info(
                "PostgreSQL schema ready: {}",
                databaseUrl
        );
    }

    public synchronized SyncStateSnapshot loadState()
            throws Exception {

        try (Connection connection =
                     openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(
                             "SELECT " +
                                     "status, ready, last_poll_at_ms, " +
                                     "last_successful_poll_at_ms, " +
                                     "last_seen_signature, last_seen_slot, " +
                                     "last_relevant_signature, last_relevant_slot, " +
                                     "last_error, economy_config_version, " +
                                     "registration_fee_lamports, " +
                                     "lamports_per_limit_step, " +
                                     "start_bonus_limit, update_fee_lamports, updated_at_ms " +
                                     "FROM solana_sync_state WHERE id = 1"
                     );
             ResultSet resultSet =
                     statement.executeQuery()) {

            if (!resultSet.next()) {
                return new SyncStateSnapshot(
                        "EMPTY",
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null
                );
            }

            Integer economyVersion =
                    getNullableInt(
                            resultSet,
                            "economy_config_version"
                    );

            ShineUsersCodec.EconomyConfigState economyConfigState =
                    null;

            if (economyVersion != null) {
                economyConfigState =
                        new ShineUsersCodec.EconomyConfigState(
                                economyVersion,
                                resultSet.getLong(
                                        "registration_fee_lamports"
                                ),
                                resultSet.getLong(
                                        "lamports_per_limit_step"
                                ),
                                resultSet.getLong(
                                        "start_bonus_limit"
                                ),
                                resultSet.getLong("update_fee_lamports")
                        );
            }

            return new SyncStateSnapshot(
                    resultSet.getString("status"),
                    resultSet.getBoolean("ready"),
                    getNullableLong(
                            resultSet,
                            "last_poll_at_ms"
                    ),
                    getNullableLong(
                            resultSet,
                            "last_successful_poll_at_ms"
                    ),
                    resultSet.getString("last_seen_signature"),
                    getNullableLong(
                            resultSet,
                            "last_seen_slot"
                    ),
                    resultSet.getString("last_relevant_signature"),
                    getNullableLong(
                            resultSet,
                            "last_relevant_slot"
                    ),
                    resultSet.getString("last_error"),
                    economyConfigState,
                    getNullableLong(
                            resultSet,
                            "updated_at_ms"
                    )
            );
        }
    }

    public synchronized boolean hasCurrentData()
            throws Exception {

        try (Connection connection =
                     openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(
                             "SELECT 1 FROM solana_user_pda_current LIMIT 1"
                     );
             ResultSet resultSet =
                     statement.executeQuery()) {

            return resultSet.next();
        }
    }

    public synchronized Map<String, ShineUsersCodec.UserPdaSnapshot> getCurrentSnapshots(
            Collection<String> pdaAddresses
    ) throws Exception {

        Map<String, ShineUsersCodec.UserPdaSnapshot> result =
                new LinkedHashMap<>();

        if (pdaAddresses == null
                || pdaAddresses.isEmpty()) {
            return result;
        }

        String placeholders =
                String.join(
                        ",",
                        Collections.nCopies(
                                pdaAddresses.size(),
                                "?"
                        )
                );

        String sql =
                "SELECT * FROM solana_user_pda_current " +
                        "WHERE pda_address IN (" + placeholders + ")";

        try (Connection connection =
                     openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            int index = 1;

            for (String address : pdaAddresses) {
                statement.setString(
                        index++,
                        address
                );
            }

            try (ResultSet resultSet =
                         statement.executeQuery()) {

                while (resultSet.next()) {
                    ShineUsersCodec.UserPdaSnapshot snapshot =
                            mapSnapshot(resultSet);
                    result.put(
                            snapshot.pdaAddress(),
                            snapshot
                    );
                }
            }
        }

        return result;
    }

    public synchronized void updateLifecycleState(
            String status,
            boolean ready,
            String lastError,
            Long lastPollAtMs,
            Long lastSuccessfulPollAtMs
    ) throws Exception {

        SyncStateSnapshot current =
                loadState();

        upsertSyncState(
                new SyncStateSnapshot(
                        status,
                        ready,
                        lastPollAtMs != null
                                ? lastPollAtMs
                                : current.lastPollAtMs(),
                        lastSuccessfulPollAtMs != null
                                ? lastSuccessfulPollAtMs
                                : current.lastSuccessfulPollAtMs(),
                        current.lastSeenSignature(),
                        current.lastSeenSlot(),
                        current.lastRelevantSignature(),
                        current.lastRelevantSlot(),
                        lastError,
                        current.economyConfigState(),
                        System.currentTimeMillis()
                )
        );
    }

    public synchronized void applyHistoryBatch(
            List<TxHistoryEntry> txEntries,
            List<ShineUsersCodec.UserPdaSnapshot> snapshots,
            List<ShineUsersCodec.NamespaceSnapshot> namespaces,
            SyncStateSnapshot newState
    ) throws Exception {

        try (Connection connection =
                     openConnection()) {

            connection.setAutoCommit(false);

            try {

                upsertTxHistory(
                        connection,
                        txEntries
                );

                insertHistorySnapshots(
                        connection,
                        snapshots
                );

                upsertNamespaceSnapshots(connection, namespaces);
                upsertCurrentSnapshots(
                        connection,
                        snapshots
                );
                syncBlockchainStateLimits(connection, snapshots);

                reconcileConfirmedKeyRotations(
                        connection,
                        snapshots
                );

                upsertSyncState(
                        connection,
                        newState
                );

                connection.commit();

            } catch (Exception exception) {

                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public synchronized void replaceCurrentFromFullSnapshot(
            List<ShineUsersCodec.UserPdaSnapshot> snapshots,
            List<ShineUsersCodec.NamespaceSnapshot> namespaces,
            SyncStateSnapshot newState
    ) throws Exception {

        try (Connection connection =
                     openConnection()) {

            connection.setAutoCommit(false);

            try {
                upsertNamespaceSnapshots(connection, namespaces);
                upsertCurrentSnapshots(
                        connection,
                        snapshots
                );
                syncBlockchainStateLimits(connection, snapshots);

                reconcileConfirmedKeyRotations(
                        connection,
                        snapshots
                );

                upsertSyncState(
                        connection,
                        newState
                );

                connection.commit();

            } catch (Exception exception) {

                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    /** Copy on-chain fork limits into the server's runtime state. 0 = unbounded.
     * Never touch block tips, used bytes, or keys. Works after PDA updates even
     * when record_number remains unchanged (future system-only limit mutation).
     */
    private void syncBlockchainStateLimits(Connection connection,
            List<ShineUsersCodec.UserPdaSnapshot> snapshots) throws SQLException {
        if (snapshots == null || snapshots.isEmpty()) return;
        try (PreparedStatement exists = connection.prepareStatement("SELECT to_regclass('public.blockchain_state_store')")) {
            try (ResultSet rs = exists.executeQuery()) {
                if (!rs.next() || rs.getString(1) == null) return;
            }
        }
        try (PreparedStatement stmt = connection.prepareStatement("""
                UPDATE blockchain_state_store SET size_limit = ?, updated_at_ms = ?
                WHERE LOWER(login) = LOWER(?) AND fork_number = ?
                """)) {
            for (ShineUsersCodec.UserPdaSnapshot snapshot : snapshots) {
                if (snapshot == null || snapshot.blockchainForks() == null) continue;
                for (ShineUsersCodec.BlockchainForkSnapshot fork : snapshot.blockchainForks()) {
                    stmt.setLong(1, fork.paidLimitBytes());
                    stmt.setLong(2, System.currentTimeMillis());
                    stmt.setString(3, snapshot.login());
                    stmt.setInt(4, fork.forkIndex() + 1);
                    stmt.addBatch();
                }
            }
            stmt.executeBatch();
        }
    }

    private void upsertTxHistory(
            Connection connection,
            List<TxHistoryEntry> txEntries
    ) throws Exception {

        if (txEntries == null
                || txEntries.isEmpty()) {
            return;
        }

        String sql =
                "INSERT INTO solana_sync_tx_history (" +
                        "signature, slot, block_time, tx_kind, " +
                        "is_relevant, affected_pda_address, affected_login, " +
                        "raw_summary_json, processed_at_ms" +
                        ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON CONFLICT (signature) DO UPDATE SET " +
                        "slot = EXCLUDED.slot, " +
                        "block_time = EXCLUDED.block_time, " +
                        "tx_kind = EXCLUDED.tx_kind, " +
                        "is_relevant = EXCLUDED.is_relevant, " +
                        "affected_pda_address = EXCLUDED.affected_pda_address, " +
                        "affected_login = EXCLUDED.affected_login, " +
                        "raw_summary_json = EXCLUDED.raw_summary_json, " +
                        "processed_at_ms = EXCLUDED.processed_at_ms";

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            for (TxHistoryEntry entry : txEntries) {

                statement.setString(
                        1,
                        entry.signature()
                );
                statement.setLong(
                        2,
                        entry.slot()
                );
                if (entry.blockTime() == null) {
                    statement.setNull(
                            3,
                            Types.BIGINT
                    );
                } else {
                    statement.setLong(
                            3,
                            entry.blockTime()
                    );
                }
                statement.setString(
                        4,
                        entry.txKind()
                );
                statement.setBoolean(
                        5,
                        entry.relevant()
                );
                statement.setString(
                        6,
                        entry.affectedPdaAddress()
                );
                statement.setString(
                        7,
                        entry.affectedLogin()
                );
                statement.setString(
                        8,
                        entry.rawSummaryJson()
                );
                statement.setLong(
                        9,
                        entry.processedAtMs()
                );
                statement.addBatch();
            }

            statement.executeBatch();
        }
    }

    private void insertHistorySnapshots(
            Connection connection,
            List<ShineUsersCodec.UserPdaSnapshot> snapshots
    ) throws Exception {

        if (snapshots == null
                || snapshots.isEmpty()) {
            return;
        }

        String sql =
                "INSERT INTO solana_user_pda_history (" +
                        "tx_signature, slot, block_time, pda_address, login, " +
                        "record_number, recovery_key, root_key, client_key, " +
                        "blockchain_name, blockchain_key, paid_limit_bytes, " +
                        "used_bytes, last_block_number, last_block_hash, " +
                        "last_block_signature, arweave_tx_id, archive_head_tx_id, archive_head_hash, is_server, " +
                        "address_format_type, address_format_version, " +
                        "server_address, sync_servers_json, access_servers_json, " +
                        "sessions_mode, sessions_json, trusted_count, " +
                        "created_at_ms, updated_at_ms, prev_record_hash, " +
                        "record_signature, raw_data_base64, saved_at_ms" +
                        ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON CONFLICT (pda_address, record_number) DO NOTHING";

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            long nowMs =
                    System.currentTimeMillis();

            for (ShineUsersCodec.UserPdaSnapshot snapshot : snapshots) {

                bindSnapshot(
                        statement,
                        snapshot,
                        nowMs
                );
                statement.addBatch();
            }

            statement.executeBatch();
        }
    }

    private void upsertNamespaceSnapshots(Connection connection,
            List<ShineUsersCodec.NamespaceSnapshot> namespaces) throws Exception {
        if (namespaces == null || namespaces.isEmpty()) return;
        String sql = """
            INSERT INTO shine_namespace_current (
                namespace, pda_address, namespace_type, min_localpart_len,
                registration_fee_lamports, currency_code, registrar_pubkey, default_server_login,
                slot, last_tx_signature, raw_data_base64
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (namespace) DO UPDATE SET
                registration_fee_lamports=EXCLUDED.registration_fee_lamports,
                currency_code=EXCLUDED.currency_code,
                slot=EXCLUDED.slot, last_tx_signature=EXCLUDED.last_tx_signature,
                raw_data_base64=EXCLUDED.raw_data_base64
            WHERE shine_namespace_current.pda_address=EXCLUDED.pda_address
              AND EXCLUDED.slot >= shine_namespace_current.slot
            """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (ShineUsersCodec.NamespaceSnapshot ns : namespaces) {
                ps.setString(1, ns.namespace()); ps.setString(2, ns.pdaAddress());
                ps.setInt(3, ns.type()); ps.setInt(4, ns.minLocalpartLength());
                ps.setBigDecimal(5, new java.math.BigDecimal(ns.registrationFeeLamports()));
                ps.setInt(6, ns.currencyCode());
                ps.setString(7, ns.registrarPublicKey());
                ps.setString(8, ns.defaultServerLogin()); ps.setLong(9, ns.slot());
                ps.setString(10, ns.lastTxSignature()); ps.setString(11, ns.rawDataBase64());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        // Namespace появляется после сервера, пересчитываем маршруты free пользователей.
        try (Statement st = connection.createStatement()) {
            st.execute("SELECT shine_refresh_user_access_servers_all()");
        }
    }

    private void upsertCurrentSnapshots(
            Connection connection,
            List<ShineUsersCodec.UserPdaSnapshot> snapshots
    ) throws Exception {

        if (snapshots == null
                || snapshots.isEmpty()) {
            return;
        }

        String sql =
                "INSERT INTO solana_user_pda_current (" +
                        "pda_address, login, normalized_login, record_number, slot, last_tx_signature, " +
                        "recovery_key, root_key, client_key, blockchain_name, " +
                        "blockchain_key, paid_limit_bytes, blockchain_forks_json, used_bytes, " +
                        "last_block_number, last_block_hash, last_block_signature, " +
                        "arweave_tx_id, archive_head_tx_id, archive_head_hash, is_server, address_format_type, " +
                        "address_format_version, server_address, sync_servers_json, " +
                        "access_servers_json, sessions_mode, sessions_json, " +
                        "trusted_count, created_at_ms, updated_at_ms, " +
                        "prev_record_hash, record_signature, raw_data_base64, " +
                        "first_seen_at_ms, last_synced_at_ms" +
                        ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON CONFLICT (pda_address) DO UPDATE SET " +
                        "login = EXCLUDED.login, " +
                        "normalized_login = EXCLUDED.normalized_login, " +
                        "record_number = EXCLUDED.record_number, " +
                        "slot = EXCLUDED.slot, " +
                        "last_tx_signature = EXCLUDED.last_tx_signature, " +
                        "recovery_key = EXCLUDED.recovery_key, " +
                        "root_key = EXCLUDED.root_key, " +
                        "client_key = EXCLUDED.client_key, " +
                        "blockchain_name = EXCLUDED.blockchain_name, " +
                        "blockchain_key = EXCLUDED.blockchain_key, " +
                        "paid_limit_bytes = EXCLUDED.paid_limit_bytes, " +
                        "blockchain_forks_json = EXCLUDED.blockchain_forks_json, " +
                        "used_bytes = EXCLUDED.used_bytes, " +
                        "last_block_number = EXCLUDED.last_block_number, " +
                        "last_block_hash = EXCLUDED.last_block_hash, " +
                        "last_block_signature = EXCLUDED.last_block_signature, " +
                        "arweave_tx_id = EXCLUDED.arweave_tx_id, " +
                        "archive_imported = CASE WHEN " +
                        "EXCLUDED.archive_head_tx_id IS DISTINCT FROM solana_user_pda_current.archive_head_tx_id " +
                        "OR EXCLUDED.archive_head_hash IS DISTINCT FROM solana_user_pda_current.archive_head_hash " +
                        "THEN FALSE ELSE solana_user_pda_current.archive_imported END, " +
                        "archive_last_imported_tx_id = CASE WHEN " +
                        "EXCLUDED.archive_head_tx_id = solana_user_pda_current.archive_head_tx_id " +
                        "AND EXCLUDED.archive_head_hash IS DISTINCT FROM solana_user_pda_current.archive_head_hash " +
                        "THEN '' ELSE solana_user_pda_current.archive_last_imported_tx_id END, " +
                        "archive_head_tx_id = EXCLUDED.archive_head_tx_id, " +
                        "archive_head_hash = EXCLUDED.archive_head_hash, " +
                        "is_server = EXCLUDED.is_server, " +
                        "address_format_type = EXCLUDED.address_format_type, " +
                        "address_format_version = EXCLUDED.address_format_version, " +
                        "server_address = EXCLUDED.server_address, " +
                        "sync_servers_json = EXCLUDED.sync_servers_json, " +
                        "access_servers_json = EXCLUDED.access_servers_json, " +
                        "sessions_mode = EXCLUDED.sessions_mode, " +
                        "sessions_json = EXCLUDED.sessions_json, " +
                        "trusted_count = EXCLUDED.trusted_count, " +
                        "created_at_ms = EXCLUDED.created_at_ms, " +
                        "updated_at_ms = EXCLUDED.updated_at_ms, " +
                        "prev_record_hash = EXCLUDED.prev_record_hash, " +
                        "record_signature = EXCLUDED.record_signature, " +
                        "raw_data_base64 = EXCLUDED.raw_data_base64, " +
                        "last_synced_at_ms = EXCLUDED.last_synced_at_ms " +
                        "WHERE EXCLUDED.record_number >= solana_user_pda_current.record_number";

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            long nowMs =
                    System.currentTimeMillis();

            for (ShineUsersCodec.UserPdaSnapshot snapshot : snapshots) {

                bindCurrentSnapshot(
                        statement,
                        snapshot,
                        nowMs
                );
                statement.addBatch();
            }

            statement.executeBatch();
        }
    }

    /**
     * Solana является источником истины для момента завершения ротации PDA.
     * После upsert current-снимка сверяем все три новых public key и новый blockchainName.
     * Совпадение переводит локальную машину ROTATING_PDA -> PDA_ROTATED в той же DB-транзакции.
     */
    private void reconcileConfirmedKeyRotations(
            Connection connection,
            List<ShineUsersCodec.UserPdaSnapshot> snapshots
    ) throws Exception {
        if (snapshots == null || snapshots.isEmpty()) return;

        String select = """
            SELECT id, new_root_key, new_blockchain_key, new_client_key, candidate_blockchain_name
            FROM key_rotation_sessions
            WHERE login = ? AND status IN ('CHAIN_READY', 'ROTATING_PDA')
            ORDER BY id DESC
            LIMIT 1
            FOR UPDATE
            """;

        for (ShineUsersCodec.UserPdaSnapshot snapshot : snapshots) {
            if (snapshot == null || snapshot.login() == null || snapshot.login().isBlank()) continue;

            try (PreparedStatement ps = connection.prepareStatement(select)) {
                ps.setString(1, snapshot.login());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) continue;

                    long rotationId = rs.getLong("id");
                    String expectedRoot = rs.getString("new_root_key");
                    String expectedBlockchain = rs.getString("new_blockchain_key");
                    String expectedClient = rs.getString("new_client_key");
                    String expectedBlockchainName = rs.getString("candidate_blockchain_name");

                    String actualRoot = keyToBase64(snapshot.rootKey());
                    String actualBlockchain = keyToBase64(snapshot.blockchainKey());
                    String actualClient = keyToBase64(snapshot.clientKey());

                    if (!expectedRoot.equals(actualRoot)
                            || !expectedBlockchain.equals(actualBlockchain)
                            || !expectedClient.equals(actualClient)
                            || !expectedBlockchainName.equals(snapshot.blockchainName())) {
                        continue;
                    }

                    long now = System.currentTimeMillis();
                    try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE key_rotation_sessions
                        SET status = 'PDA_ROTATED',
                            pda_rotation_signature = COALESCE(pda_rotation_signature, ?),
                            updated_at_ms = ?,
                            last_error = NULL,
                            last_error_at_ms = NULL
                        WHERE id = ? AND status IN ('CHAIN_READY', 'ROTATING_PDA')
                        """)) {
                        update.setString(1, snapshot.lastTxSignature() == null || snapshot.lastTxSignature().isBlank() ? null : snapshot.lastTxSignature());
                        update.setLong(2, now);
                        update.setLong(3, rotationId);
                        if (update.executeUpdate() != 1) continue;
                    }
                    try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE solana_user_pda_current
                        SET rotation_status = 'PDA_ROTATED', rotation_session_id = ?
                        WHERE login = ? AND rotation_session_id = ? AND rotation_status IN ('CHAIN_READY', 'ROTATING_PDA')
                        """)) {
                        update.setLong(1, rotationId);
                        update.setString(2, snapshot.login());
                        update.setLong(3, rotationId);
                        if (update.executeUpdate() != 1) {
                            throw new SQLException("Rotation session is not attached to synced login=" + snapshot.login());
                        }
                    }
                }
            }
        }
    }

    private static String keyToBase64(String base58) {
        if (base58 == null || base58.isBlank()) return "";
        byte[] decoded = Base58Util.decode(base58);
        if (decoded.length != 32) return "";
        return java.util.Base64.getEncoder().encodeToString(decoded);
    }

    private void bindSnapshot(
            PreparedStatement statement,
            ShineUsersCodec.UserPdaSnapshot snapshot,
            long nowMs
    ) throws Exception {
        int i = 1;
        statement.setString(i++, snapshot.lastTxSignature());
        statement.setLong(i++, snapshot.slot());
        statement.setNull(i++, Types.BIGINT);
        statement.setString(i++, snapshot.pdaAddress());
        statement.setString(i++, snapshot.login());
        statement.setInt(i++, snapshot.recordNumber());
        statement.setString(i++, snapshot.recoveryKey());
        statement.setString(i++, snapshot.rootKey());
        statement.setString(i++, snapshot.clientKey());
        statement.setString(i++, snapshot.blockchainName());
        statement.setString(i++, snapshot.blockchainKey());
        statement.setLong(i++, snapshot.paidLimitBytes());
        statement.setLong(i++, snapshot.usedBytes());
        statement.setInt(i++, snapshot.lastBlockNumber());
        statement.setString(i++, snapshot.lastBlockHash());
        statement.setString(i++, snapshot.lastBlockSignature());
        statement.setString(i++, snapshot.arweaveTxId());
        statement.setString(i++, snapshot.archiveHeadTxId());
        statement.setString(i++, snapshot.archiveHeadHash());
        statement.setBoolean(i++, snapshot.isServer());
        statement.setInt(i++, snapshot.addressFormatType());
        statement.setInt(i++, snapshot.addressFormatVersion());
        statement.setString(i++, snapshot.serverAddress());
        statement.setString(i++, writeJson(snapshot.syncServers()));
        statement.setString(i++, writeJson(snapshot.accessServers()));
        statement.setInt(i++, snapshot.sessionsMode());
        statement.setString(i++, writeJson(snapshot.sessions()));
        statement.setInt(i++, snapshot.trustedCount());
        statement.setLong(i++, snapshot.createdAtMs());
        statement.setLong(i++, snapshot.updatedAtMs());
        statement.setString(i++, snapshot.prevRecordHash());
        statement.setString(i++, snapshot.recordSignature());
        statement.setString(i++, snapshot.rawDataBase64());
        statement.setLong(i, nowMs);
    }

    private void bindCurrentSnapshot(
            PreparedStatement statement,
            ShineUsersCodec.UserPdaSnapshot snapshot,
            long nowMs
    ) throws Exception {
        int i=1;
        statement.setString(i++, snapshot.pdaAddress());
        statement.setString(i++, snapshot.login());
        statement.setString(i++, normalizeLogin(snapshot.login()));
        statement.setInt(i++, snapshot.recordNumber());
        statement.setLong(i++, snapshot.slot());
        statement.setString(i++, snapshot.lastTxSignature());
        statement.setString(i++, snapshot.recoveryKey());
        statement.setString(i++, snapshot.rootKey());
        statement.setString(i++, snapshot.clientKey());
        statement.setString(i++, snapshot.blockchainName());
        statement.setString(i++, snapshot.blockchainKey());
        statement.setLong(i++, snapshot.paidLimitBytes());
        statement.setString(i++, writeJson(snapshot.blockchainForks()));
        statement.setLong(i++, snapshot.usedBytes());
        statement.setInt(i++, snapshot.lastBlockNumber());
        statement.setString(i++, snapshot.lastBlockHash());
        statement.setString(i++, snapshot.lastBlockSignature());
        statement.setString(i++, snapshot.arweaveTxId());
        statement.setString(i++, snapshot.archiveHeadTxId());
        statement.setString(i++, snapshot.archiveHeadHash());
        statement.setBoolean(i++, snapshot.isServer());
        statement.setInt(i++, snapshot.addressFormatType());
        statement.setInt(i++, snapshot.addressFormatVersion());
        statement.setString(i++, snapshot.serverAddress());
        statement.setString(i++, writeJson(snapshot.syncServers()));
        statement.setString(i++, writeJson(snapshot.accessServers()));
        statement.setInt(i++, snapshot.sessionsMode());
        statement.setString(i++, writeJson(snapshot.sessions()));
        statement.setInt(i++, snapshot.trustedCount());
        statement.setLong(i++, snapshot.createdAtMs());
        statement.setLong(i++, snapshot.updatedAtMs());
        statement.setString(i++, snapshot.prevRecordHash());
        statement.setString(i++, snapshot.recordSignature());
        statement.setString(i++, snapshot.rawDataBase64());
        statement.setLong(i++, nowMs);
        statement.setLong(i, nowMs);
    }

    private String normalizeLogin(String login) {
        return login == null ? "" : login.trim().toLowerCase(Locale.ROOT);
    }

    private ShineUsersCodec.UserPdaSnapshot mapSnapshot(
            ResultSet resultSet
    ) throws Exception {

        List<String> syncServers =
                Arrays.asList(
                        mapper.readValue(
                                resultSet.getString("sync_servers_json"),
                                String[].class
                        )
                );

        List<String> accessServers =
                Arrays.asList(
                        mapper.readValue(
                                resultSet.getString("access_servers_json"),
                                String[].class
                        )
                );

        List<ShineUsersCodec.UserSessionSnapshot> sessions =
                Arrays.asList(
                        mapper.readValue(
                                resultSet.getString("sessions_json"),
                                ShineUsersCodec.UserSessionSnapshot[].class
                        )
                );

        String forksJson = resultSet.getString("blockchain_forks_json");
        List<ShineUsersCodec.BlockchainForkSnapshot> blockchainForks =
                forksJson == null || forksJson.isBlank()
                        ? List.of()
                        : Arrays.asList(
                                mapper.readValue(
                                        forksJson,
                                        ShineUsersCodec.BlockchainForkSnapshot[].class
                                )
                        );

        return new ShineUsersCodec.UserPdaSnapshot(
                resultSet.getString("pda_address"),
                resultSet.getString("login"),
                resultSet.getInt("record_number"),
                resultSet.getLong("slot"),
                resultSet.getString("last_tx_signature"),
                resultSet.getString("recovery_key"),
                resultSet.getString("root_key"),
                resultSet.getString("client_key"),
                resultSet.getString("blockchain_name"),
                resultSet.getString("blockchain_key"),
                resultSet.getLong("paid_limit_bytes"),
                resultSet.getLong("used_bytes"),
                resultSet.getInt("last_block_number"),
                resultSet.getString("last_block_hash"),
                resultSet.getString("last_block_signature"),
                resultSet.getString("arweave_tx_id"),
                resultSet.getString("archive_head_tx_id"),
                resultSet.getString("archive_head_hash"),
                resultSet.getBoolean("is_server"),
                resultSet.getInt("address_format_type"),
                resultSet.getInt("address_format_version"),
                resultSet.getString("server_address"),
                List.copyOf(syncServers),
                List.copyOf(accessServers),
                resultSet.getInt("sessions_mode"),
                List.copyOf(sessions),
                resultSet.getInt("trusted_count"),
                resultSet.getLong("created_at_ms"),
                resultSet.getLong("updated_at_ms"),
                resultSet.getString("prev_record_hash"),
                resultSet.getString("record_signature"),
                resultSet.getString("raw_data_base64"),
                List.copyOf(blockchainForks)
        );
    }

    private void upsertSyncState(
            SyncStateSnapshot snapshot
    ) throws Exception {

        try (Connection connection =
                     openConnection()) {
            upsertSyncState(
                    connection,
                    snapshot
            );
        }
    }

    private void upsertSyncState(
            Connection connection,
            SyncStateSnapshot snapshot
    ) throws Exception {

        String sql =
                "INSERT INTO solana_sync_state (" +
                        "id, status, ready, last_poll_at_ms, " +
                        "last_successful_poll_at_ms, last_seen_signature, " +
                        "last_seen_slot, last_relevant_signature, " +
                        "last_relevant_slot, last_error, economy_config_version, " +
                        "registration_fee_lamports, lamports_per_limit_step, " +
                        "start_bonus_limit, update_fee_lamports, updated_at_ms" +
                        ") VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON CONFLICT (id) DO UPDATE SET " +
                        "status = EXCLUDED.status, " +
                        "ready = EXCLUDED.ready, " +
                        "last_poll_at_ms = EXCLUDED.last_poll_at_ms, " +
                        "last_successful_poll_at_ms = EXCLUDED.last_successful_poll_at_ms, " +
                        "last_seen_signature = EXCLUDED.last_seen_signature, " +
                        "last_seen_slot = EXCLUDED.last_seen_slot, " +
                        "last_relevant_signature = EXCLUDED.last_relevant_signature, " +
                        "last_relevant_slot = EXCLUDED.last_relevant_slot, " +
                        "last_error = EXCLUDED.last_error, " +
                        "economy_config_version = EXCLUDED.economy_config_version, " +
                        "registration_fee_lamports = EXCLUDED.registration_fee_lamports, " +
                        "lamports_per_limit_step = EXCLUDED.lamports_per_limit_step, " +
                        "start_bonus_limit = EXCLUDED.start_bonus_limit, " +
                        "update_fee_lamports = EXCLUDED.update_fee_lamports, " +
                        "updated_at_ms = EXCLUDED.updated_at_ms";

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, snapshot.status());
            statement.setBoolean(2, snapshot.ready());
            bindNullableLong(statement, 3, snapshot.lastPollAtMs());
            bindNullableLong(statement, 4, snapshot.lastSuccessfulPollAtMs());
            statement.setString(5, snapshot.lastSeenSignature());
            bindNullableLong(statement, 6, snapshot.lastSeenSlot());
            statement.setString(7, snapshot.lastRelevantSignature());
            bindNullableLong(statement, 8, snapshot.lastRelevantSlot());
            statement.setString(9, snapshot.lastError());

            if (snapshot.economyConfigState() == null) {
                statement.setNull(10, Types.INTEGER);
                statement.setNull(11, Types.BIGINT);
                statement.setNull(12, Types.BIGINT);
                statement.setNull(13, Types.BIGINT);
                statement.setNull(14, Types.BIGINT);
            } else {
                statement.setInt(10, snapshot.economyConfigState().version());
                statement.setLong(11, snapshot.economyConfigState().registrationFeeLamports());
                statement.setLong(12, snapshot.economyConfigState().lamportsPerLimitStep());
                statement.setLong(13, snapshot.economyConfigState().startBonusLimit());
                statement.setLong(14, snapshot.economyConfigState().updateFeeLamports());
            }

            bindNullableLong(statement, 15, snapshot.updatedAtMs());
            statement.executeUpdate();
        }
    }

    private void migrate()
            throws Exception {

        try (Connection connection =
                     openConnection();
             Statement statement =
                     connection.createStatement()) {

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS solana_sync_state (" +
                            "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                            "status TEXT NOT NULL, " +
                            "ready BOOLEAN NOT NULL DEFAULT FALSE, " +
                            "last_poll_at_ms BIGINT, " +
                            "last_successful_poll_at_ms BIGINT, " +
                            "last_seen_signature TEXT, " +
                            "last_seen_slot BIGINT, " +
                            "last_relevant_signature TEXT, " +
                            "last_relevant_slot BIGINT, " +
                            "last_error TEXT, " +
                            "economy_config_version INTEGER, " +
                            "registration_fee_lamports BIGINT, " +
                            "lamports_per_limit_step BIGINT, " +
                            "start_bonus_limit BIGINT, " +
                            "update_fee_lamports BIGINT, " +
                            "updated_at_ms BIGINT" +
                            ")"
            );

            statement.executeUpdate("ALTER TABLE solana_sync_state ADD COLUMN IF NOT EXISTS update_fee_lamports BIGINT");

            statement.executeUpdate(
                    "INSERT INTO solana_sync_state (id, status, ready) " +
                            "VALUES (1, 'EMPTY', FALSE) " +
                            "ON CONFLICT (id) DO NOTHING"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS solana_sync_tx_history (" +
                            "signature TEXT PRIMARY KEY, " +
                            "slot BIGINT NOT NULL, " +
                            "block_time BIGINT, " +
                            "tx_kind TEXT NOT NULL, " +
                            "is_relevant BOOLEAN NOT NULL, " +
                            "affected_pda_address TEXT, " +
                            "affected_login TEXT, " +
                            "raw_summary_json TEXT NOT NULL, " +
                            "processed_at_ms BIGINT NOT NULL" +
                            ")"
            );

            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_sync_tx_history_slot " +
                            "ON solana_sync_tx_history(slot)"
            );
            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_sync_tx_history_relevant " +
                            "ON solana_sync_tx_history(is_relevant)"
            );
            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_sync_tx_history_login " +
                            "ON solana_sync_tx_history(affected_login)"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS solana_user_pda_current (" +
                            "pda_address TEXT PRIMARY KEY, " +
                            "login TEXT NOT NULL UNIQUE, " +
                            "normalized_login TEXT NOT NULL, " +
                            "record_number INTEGER NOT NULL, " +
                            "slot BIGINT NOT NULL, " +
                            "last_tx_signature TEXT NOT NULL, " +
                            "recovery_key TEXT NOT NULL, " +
                            "root_key TEXT NOT NULL, " +
                            "client_key TEXT NOT NULL, " +
                            "blockchain_name TEXT NOT NULL, " +
                            "blockchain_key TEXT NOT NULL, " +
                            "paid_limit_bytes BIGINT NOT NULL, " +
                            "blockchain_forks_json TEXT NOT NULL DEFAULT '[]', " +
                            "used_bytes BIGINT NOT NULL, " +
                            "last_block_number INTEGER NOT NULL, " +
                            "last_block_hash TEXT NOT NULL, " +
                            "last_block_signature TEXT NOT NULL, " +
                            "arweave_tx_id TEXT NOT NULL, " +
                            "archive_head_tx_id TEXT NOT NULL DEFAULT '', " +
                            "archive_head_hash TEXT NOT NULL DEFAULT '', " +
                            "is_server BOOLEAN NOT NULL, " +
                            "address_format_type INTEGER NOT NULL, " +
                            "address_format_version INTEGER NOT NULL, " +
                            "server_address TEXT NOT NULL, " +
                            "sync_servers_json TEXT NOT NULL, " +
                            "access_servers_json TEXT NOT NULL, " +
                            "sessions_mode INTEGER NOT NULL, " +
                            "sessions_json TEXT NOT NULL, " +
                            "trusted_count INTEGER NOT NULL, " +
                            "created_at_ms BIGINT NOT NULL, " +
                            "updated_at_ms BIGINT NOT NULL, " +
                            "prev_record_hash TEXT NOT NULL, " +
                            "record_signature TEXT NOT NULL, " +
                            "raw_data_base64 TEXT NOT NULL, " +
                            "first_seen_at_ms BIGINT NOT NULL, " +
                            "last_synced_at_ms BIGINT NOT NULL" +
                            ")"
            );
            statement.executeUpdate(
                    "ALTER TABLE solana_user_pda_current " +
                            "ADD COLUMN IF NOT EXISTS normalized_login TEXT"
            );
            statement.executeUpdate(
                    "UPDATE solana_user_pda_current " +
                            "SET normalized_login = LOWER(BTRIM(login)) " +
                            "WHERE normalized_login IS NULL " +
                            "   OR normalized_login <> LOWER(BTRIM(login))"
            );

            statement.executeUpdate("ALTER TABLE solana_user_pda_current ADD COLUMN IF NOT EXISTS blockchain_forks_json TEXT NOT NULL DEFAULT '[]'");
            statement.executeUpdate("ALTER TABLE solana_user_pda_current ADD COLUMN IF NOT EXISTS archive_head_tx_id TEXT NOT NULL DEFAULT ''");
            statement.executeUpdate("ALTER TABLE solana_user_pda_current ADD COLUMN IF NOT EXISTS archive_head_hash TEXT NOT NULL DEFAULT ''");

            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_pda_current_slot " +
                            "ON solana_user_pda_current(slot)"
            );
            statement.executeUpdate(
                    "CREATE UNIQUE INDEX IF NOT EXISTS uq_solana_user_pda_current_normalized_login " +
                            "ON solana_user_pda_current(normalized_login)"
            );
            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_pda_current_normalized_login " +
                            "ON solana_user_pda_current(normalized_login)"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS solana_user_pda_history (" +
                            "id BIGSERIAL PRIMARY KEY, " +
                            "tx_signature TEXT NOT NULL, " +
                            "slot BIGINT NOT NULL, " +
                            "block_time BIGINT, " +
                            "pda_address TEXT NOT NULL, " +
                            "login TEXT NOT NULL, " +
                            "record_number INTEGER NOT NULL, " +
                            "recovery_key TEXT NOT NULL, " +
                            "root_key TEXT NOT NULL, " +
                            "client_key TEXT NOT NULL, " +
                            "blockchain_name TEXT NOT NULL, " +
                            "blockchain_key TEXT NOT NULL, " +
                            "paid_limit_bytes BIGINT NOT NULL, " +
                            "used_bytes BIGINT NOT NULL, " +
                            "last_block_number INTEGER NOT NULL, " +
                            "last_block_hash TEXT NOT NULL, " +
                            "last_block_signature TEXT NOT NULL, " +
                            "arweave_tx_id TEXT NOT NULL, " +
                            "archive_head_tx_id TEXT NOT NULL DEFAULT '', " +
                            "archive_head_hash TEXT NOT NULL DEFAULT '', " +
                            "is_server BOOLEAN NOT NULL, " +
                            "address_format_type INTEGER NOT NULL, " +
                            "address_format_version INTEGER NOT NULL, " +
                            "server_address TEXT NOT NULL, " +
                            "sync_servers_json TEXT NOT NULL, " +
                            "access_servers_json TEXT NOT NULL, " +
                            "sessions_mode INTEGER NOT NULL, " +
                            "sessions_json TEXT NOT NULL, " +
                            "trusted_count INTEGER NOT NULL, " +
                            "created_at_ms BIGINT NOT NULL, " +
                            "updated_at_ms BIGINT NOT NULL, " +
                            "prev_record_hash TEXT NOT NULL, " +
                            "record_signature TEXT NOT NULL, " +
                            "raw_data_base64 TEXT NOT NULL, " +
                            "saved_at_ms BIGINT NOT NULL, " +
                            "UNIQUE (pda_address, record_number)" +
                            ")"
            );

            statement.executeUpdate("ALTER TABLE solana_user_pda_history ADD COLUMN IF NOT EXISTS archive_head_tx_id TEXT NOT NULL DEFAULT ''");
            statement.executeUpdate("ALTER TABLE solana_user_pda_history ADD COLUMN IF NOT EXISTS archive_head_hash TEXT NOT NULL DEFAULT ''");

            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_pda_history_login " +
                            "ON solana_user_pda_history(login)"
            );
            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_pda_history_slot " +
                            "ON solana_user_pda_history(slot)"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS user_access_servers_current (" +
                            "user_login TEXT NOT NULL REFERENCES solana_user_pda_current(login) ON DELETE CASCADE, " +
                            "server_login TEXT NOT NULL REFERENCES solana_user_pda_current(login) ON DELETE CASCADE, " +
                            "server_url TEXT NOT NULL, " +
                            "server_client_key TEXT NOT NULL, " +
                            "user_record_number INTEGER NOT NULL, " +
                            "user_updated_at_ms BIGINT NOT NULL, " +
                            "server_record_number INTEGER NOT NULL, " +
                            "server_updated_at_ms BIGINT NOT NULL, " +
                            "refreshed_at_ms BIGINT NOT NULL, " +
                            "PRIMARY KEY (user_login, server_login)" +
                            ")"
            );

            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_access_servers_user " +
                            "ON user_access_servers_current(user_login)"
            );
            statement.executeUpdate(
                    "CREATE INDEX IF NOT EXISTS idx_user_access_servers_server " +
                            "ON user_access_servers_current(server_login)"
            );

            // После PostgreSQL migration_v33 функции маршрутизации принадлежат
            // общему реестру логических identity, их нельзя перезаписывать
            // legacy Solana-only вариантом при старте sync.
            boolean hasIdentityTable;
            try (ResultSet check = statement.executeQuery(
                    "SELECT to_regclass('user_identity_current') IS NOT NULL")) {
                check.next();
                hasIdentityTable = check.getBoolean(1);
            }
            if (!hasIdentityTable) {
            statement.execute(
                    """
                    CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_for_user(p_user_login TEXT)
                    RETURNS VOID
                    LANGUAGE plpgsql
                    AS $$
                    BEGIN
                        IF p_user_login IS NULL OR btrim(p_user_login) = '' THEN
                            RETURN;
                        END IF;

                        DELETE FROM user_access_servers_current
                        WHERE LOWER(user_login) = LOWER(p_user_login);

                        INSERT INTO user_access_servers_current (
                            user_login,
                            server_login,
                            server_url,
                            server_client_key,
                            user_record_number,
                            user_updated_at_ms,
                            server_record_number,
                            server_updated_at_ms,
                            refreshed_at_ms
                        )
                        SELECT
                            u.login,
                            s.login,
                            s.server_address,
                            s.client_key,
                            u.record_number,
                            u.updated_at_ms,
                            s.record_number,
                            s.updated_at_ms,
                            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                        FROM solana_user_pda_current u
                        CROSS JOIN LATERAL (
                            SELECT login_value
                            FROM jsonb_array_elements_text(
                                CASE
                                    WHEN btrim(COALESCE(u.access_servers_json, '')) = '' THEN '[]'::jsonb
                                    ELSE u.access_servers_json::jsonb
                                END
                            ) WITH ORDINALITY AS access_server(login_value, ord)
                            WHERE ord = 1
                        ) AS access_server
                        JOIN solana_user_pda_current s
                          ON LOWER(s.login) = LOWER(btrim(access_server.login_value))
                         AND s.is_server = TRUE
                         AND btrim(COALESCE(s.server_address, '')) <> ''
                        WHERE LOWER(u.login) = LOWER(p_user_login)
                        ON CONFLICT (user_login, server_login) DO UPDATE SET
                            server_url = EXCLUDED.server_url,
                            server_client_key = EXCLUDED.server_client_key,
                            user_record_number = EXCLUDED.user_record_number,
                            user_updated_at_ms = EXCLUDED.user_updated_at_ms,
                            server_record_number = EXCLUDED.server_record_number,
                            server_updated_at_ms = EXCLUDED.server_updated_at_ms,
                            refreshed_at_ms = EXCLUDED.refreshed_at_ms;
                    END;
                    $$;
                    """
            );

            statement.execute(
                    """
                    CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_for_server(p_server_login TEXT)
                    RETURNS VOID
                    LANGUAGE plpgsql
                    AS $$
                    DECLARE
                        affected_user RECORD;
                    BEGIN
                        IF p_server_login IS NULL OR btrim(p_server_login) = '' THEN
                            RETURN;
                        END IF;

                        DELETE FROM user_access_servers_current
                        WHERE LOWER(server_login) = LOWER(p_server_login);

                        FOR affected_user IN
                            SELECT u.login
                            FROM solana_user_pda_current u
                            CROSS JOIN LATERAL (
                                SELECT login_value
                                FROM jsonb_array_elements_text(
                                    CASE
                                        WHEN btrim(COALESCE(u.access_servers_json, '')) = '' THEN '[]'::jsonb
                                        ELSE u.access_servers_json::jsonb
                                    END
                                ) WITH ORDINALITY AS access_server(login_value, ord)
                                WHERE ord = 1
                            ) AS access_server
                            WHERE LOWER(btrim(access_server.login_value)) = LOWER(p_server_login)
                        LOOP
                            PERFORM shine_refresh_user_access_servers_for_user(affected_user.login);
                        END LOOP;
                    END;
                    $$;
                    """
            );

            statement.execute(
                    """
                    CREATE OR REPLACE FUNCTION shine_refresh_user_access_servers_all()
                    RETURNS VOID
                    LANGUAGE plpgsql
                    AS $$
                    DECLARE
                        affected_user RECORD;
                    BEGIN
                        TRUNCATE TABLE user_access_servers_current;

                        FOR affected_user IN
                            SELECT login
                            FROM solana_user_pda_current
                        LOOP
                            PERFORM shine_refresh_user_access_servers_for_user(affected_user.login);
                        END LOOP;
                    END;
                    $$;
                    """
            );

            statement.execute(
                    """
                    CREATE OR REPLACE FUNCTION trg_refresh_user_access_servers_from_user_pda_row()
                    RETURNS TRIGGER
                    LANGUAGE plpgsql
                    AS $$
                    BEGIN
                        IF TG_OP = 'DELETE' THEN
                            PERFORM shine_refresh_user_access_servers_for_user(OLD.login);
                            PERFORM shine_refresh_user_access_servers_for_server(OLD.login);
                            RETURN OLD;
                        END IF;

                        IF TG_OP = 'UPDATE' AND LOWER(OLD.login) <> LOWER(NEW.login) THEN
                            PERFORM shine_refresh_user_access_servers_for_user(OLD.login);
                            PERFORM shine_refresh_user_access_servers_for_server(OLD.login);
                        END IF;

                        PERFORM shine_refresh_user_access_servers_for_user(NEW.login);
                        PERFORM shine_refresh_user_access_servers_for_server(NEW.login);
                        RETURN NEW;
                    END;
                    $$;
                    """
            );

            statement.execute(
                    """
                    CREATE OR REPLACE FUNCTION trg_refresh_user_access_servers_from_user_pda_truncate()
                    RETURNS TRIGGER
                    LANGUAGE plpgsql
                    AS $$
                    BEGIN
                        TRUNCATE TABLE user_access_servers_current;
                        RETURN NULL;
                    END;
                    $$;
                    """
            );

            statement.executeUpdate(
                    "DROP TRIGGER IF EXISTS trg_refresh_user_access_servers_row ON solana_user_pda_current"
            );
            statement.executeUpdate(
                    "CREATE TRIGGER trg_refresh_user_access_servers_row " +
                            "AFTER INSERT OR UPDATE OR DELETE ON solana_user_pda_current " +
                            "FOR EACH ROW " +
                            "EXECUTE FUNCTION trg_refresh_user_access_servers_from_user_pda_row()"
            );

            statement.executeUpdate(
                    "DROP TRIGGER IF EXISTS trg_refresh_user_access_servers_truncate ON solana_user_pda_current"
            );
            statement.executeUpdate(
                    "CREATE TRIGGER trg_refresh_user_access_servers_truncate " +
                            "AFTER TRUNCATE ON solana_user_pda_current " +
                            "FOR EACH STATEMENT " +
                            "EXECUTE FUNCTION trg_refresh_user_access_servers_from_user_pda_truncate()"
            );

            }

            statement.execute("SELECT shine_refresh_user_access_servers_all()");
        }
    }

    private Connection openConnection()
            throws Exception {
        return DriverManager.getConnection(
                databaseUrl,
                databaseUser,
                databasePassword
        );
    }

    private static void bindNullableLong(
            PreparedStatement statement,
            int index,
            Long value
    ) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private static Long getNullableLong(
            ResultSet resultSet,
            String column
    ) throws SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }

    private static Integer getNullableInt(
            ResultSet resultSet,
            String column
    ) throws SQLException {
        int value = resultSet.getInt(column);
        return resultSet.wasNull() ? null : value;
    }

    private String writeJson(
            Object value
    ) throws JsonProcessingException {
        return mapper.writeValueAsString(value);
    }

    @Override
    public void close() {
    }

    public record TxHistoryEntry(
            String signature,
            long slot,
            Long blockTime,
            String txKind,
            boolean relevant,
            String affectedPdaAddress,
            String affectedLogin,
            String rawSummaryJson,
            long processedAtMs
    ) {
    }

    public record SyncStateSnapshot(
            String status,
            boolean ready,
            Long lastPollAtMs,
            Long lastSuccessfulPollAtMs,
            String lastSeenSignature,
            Long lastSeenSlot,
            String lastRelevantSignature,
            Long lastRelevantSlot,
            String lastError,
            ShineUsersCodec.EconomyConfigState economyConfigState,
            Long updatedAtMs
    ) {
    }
}
