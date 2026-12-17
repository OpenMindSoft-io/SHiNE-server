package sync.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sync.codec.ShineUsersCodec;
import sync.config.AppConfig;
import sync.model.ProgramAccountUpdate;
import sync.model.SnapshotResult;
import sync.source.AccountUpdateListener;
import sync.source.ConnectionListener;
import sync.source.rpc.SolanaRpcClient;
import sync.source.rpc.SolanaWebSocketClient;
import sync.storage.postgres.PostgresStorageRepository;
import sync.util.SolanaPdaUtil;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SolanaUsersSyncService
        implements AutoCloseable {

    private static final int FULL_SNAPSHOT_PROGRESS_STEP =
            100;

    private static final Logger log =
            LoggerFactory.getLogger(
                    SolanaUsersSyncService.class
            );

    private final AppConfig config;
    private final ObjectMapper mapper;
    private final PostgresStorageRepository storage;
    private final SolanaRpcClient rpcClient;
    private final SolanaWebSocketClient webSocketClient;
    private final ExecutorService syncExecutor;
    private final ScheduledExecutorService pollScheduler;
    private final CompletableFuture<Void> readyFuture =
            new CompletableFuture<>();
    private final AtomicBoolean closed =
            new AtomicBoolean(false);
    private final AtomicBoolean syncRequested =
            new AtomicBoolean(false);
    private final AtomicBoolean syncWorkerScheduled =
            new AtomicBoolean(false);
    private final String economyConfigPda;
    private final SupportHistoryIndexer supportHistoryIndexer;

    private volatile boolean initialSyncCompleted =
            false;

    public SolanaUsersSyncService(
            AppConfig config
    ) throws Exception {

        this.config =
                config;

        this.mapper =
                new ObjectMapper();

        this.storage =
                new PostgresStorageRepository(
                        config.databaseUrl(),
                        config.databaseUser(),
                        config.databasePassword(),
                        mapper
                );

        this.rpcClient =
                new SolanaRpcClient(
                        config.rpcUrl(),
                        config.programId(),
                        config.commitment()
                );

        this.webSocketClient =
                new SolanaWebSocketClient(
                        config.websocketUrl(),
                        config.programId(),
                        config.commitment()
                );

        this.syncExecutor =
                Executors.newSingleThreadExecutor(
                        runnable -> {
                            Thread thread =
                                    new Thread(
                                            runnable,
                                            "solana-users-sync-worker"
                                    );
                            thread.setDaemon(true);
                            return thread;
                        }
                );

        this.pollScheduler =
                Executors.newSingleThreadScheduledExecutor(
                        runnable -> {
                            Thread thread =
                                    new Thread(
                                            runnable,
                                            "solana-users-sync-periodic"
                                    );
                            thread.setDaemon(true);
                            return thread;
                        }
                );

        this.economyConfigPda =
                SolanaPdaUtil.findProgramAddress(
                        List.of(
                                "shine_users_economy_config"
                                        .getBytes(StandardCharsets.UTF_8)
                        ),
                        config.programId()
                );
        this.supportHistoryIndexer = new SupportHistoryIndexer(config, economyConfigPda);
    }

    public void start()
            throws Exception {

        log.info(
                "Starting sync service. programId={} economyConfigPda={} pollInterval={}",
                config.programId(),
                economyConfigPda,
                config.pollInterval()
        );

        storage.updateLifecycleState(
                "STARTING",
                false,
                null,
                null,
                null
        );

        webSocketClient.start(
                new AccountUpdateListener() {
                    @Override
                    public void onAccountUpdate(
                            ProgramAccountUpdate update
                    ) {
                        log.debug(
                                "Realtime notification received. address={} slot={}",
                                update.address(),
                                update.slot()
                        );
                        requestSync(
                                "realtime"
                        );
                    }
                },
                new ConnectionListener() {
                    @Override
                    public void onConnected(
                            boolean firstConnection
                    ) {
                        log.info(
                                "Solana websocket connected. firstConnection={}",
                                firstConnection
                        );
                        requestSync(
                                firstConnection
                                        ? "initial-connect"
                                        : "reconnect"
                        );
                    }

                    @Override
                    public void onDisconnected(
                            Throwable cause
                    ) {
                        log.warn(
                                "Solana websocket disconnected: {}",
                                cause == null
                                        ? "unknown"
                                        : cause.getMessage()
                        );
                    }
                }
        );

        long periodSeconds =
                config.pollInterval()
                        .getSeconds();

        pollScheduler.scheduleWithFixedDelay(
                () -> requestSync(
                        "periodic"
                ),
                periodSeconds,
                periodSeconds,
                TimeUnit.SECONDS
        );
    }

    public void awaitReady()
            throws Exception {
        readyFuture.get();
    }

    public boolean isReady() {
        return readyFuture.isDone()
                && !readyFuture.isCompletedExceptionally();
    }

    private void requestSync(
            String reason
    ) {

        if (closed.get()) {
            return;
        }

        syncRequested.set(true);

        if (!syncWorkerScheduled.compareAndSet(
                false,
                true
        )) {
            return;
        }

        syncExecutor.submit(
                () -> runSyncLoop(reason)
        );
    }

    private void runSyncLoop(
            String firstReason
    ) {

        String reason =
                firstReason;

        try {

            while (!closed.get()) {

                boolean shouldRun =
                        syncRequested.getAndSet(false);

                if (!shouldRun) {
                    return;
                }

                performSync(reason);
                reason = "coalesced";
            }

        } catch (Exception exception) {

            log.error(
                    "Sync loop failed",
                    exception
            );

            try {
                storage.updateLifecycleState(
                        "FAILED",
                        false,
                        exception.getMessage(),
                        System.currentTimeMillis(),
                        null
                );
            } catch (Exception storageException) {
                log.error(
                        "Failed to persist sync failure state",
                        storageException
                );
            }

            readyFuture.completeExceptionally(
                    exception
            );

        } finally {

            syncWorkerScheduled.set(false);

            if (syncRequested.get()
                    && !closed.get()
                    && syncWorkerScheduled.compareAndSet(
                    false,
                    true
            )) {
                syncExecutor.submit(
                        () -> runSyncLoop("rescheduled")
                );
            }
        }
    }

    private void performSync(
            String reason
    ) throws Exception {

        long nowMs =
                System.currentTimeMillis();

        // Финансовый checkpoint независим от snapshot PDA. Историю не пропускаем.
        supportHistoryIndexer.sync();

        PostgresStorageRepository.SyncStateSnapshot state =
                storage.loadState();

        log.info(
                "Starting history sync. reason={} lastSeenSignature={}",
                reason,
                state.lastSeenSignature()
        );

        storage.updateLifecycleState(
                initialSyncCompleted
                        ? "SYNCING"
                        : "BOOTSTRAPPING",
                false,
                null,
                nowMs,
                null
        );

        SolanaRpcClient.SignatureFetchResult fetchResult =
                rpcClient.getSignaturesForAddressSince(
                        economyConfigPda,
                        state.lastSeenSignature()
                );

        if (state.lastSeenSignature() == null) {
            log.warn(
                    "History checkpoint is empty. Running current-state full snapshot bootstrap instead of replaying all historical transactions."
            );

            runFullSnapshotFallback(
                    state,
                    fetchResult,
                    nowMs
            );

            markReadyAfterSync(
                    state,
                    nowMs
            );

            return;
        }

        if (state.lastSeenSignature() != null
                && !fetchResult.anchorFound()) {

            log.error(
                    "History anchor signature not found anymore: {}. Running current-state full snapshot fallback.",
                    state.lastSeenSignature()
            );

            runFullSnapshotFallback(
                    state,
                    fetchResult,
                    nowMs
            );

            markReadyAfterSync(
                    state,
                    nowMs
            );

            return;
        }

        if (fetchResult.signatures().isEmpty()) {

            PostgresStorageRepository.SyncStateSnapshot newState =
                    new PostgresStorageRepository.SyncStateSnapshot(
                            "READY",
                            true,
                            nowMs,
                            nowMs,
                            state.lastSeenSignature(),
                            state.lastSeenSlot(),
                            state.lastRelevantSignature(),
                            state.lastRelevantSlot(),
                            null,
                            state.economyConfigState(),
                            nowMs
                    );

            storage.applyHistoryBatch(
                    List.of(),
                    List.of(),
                    List.of(),
                    newState
            );

            log.info(
                    "History sync completed with no new transactions."
            );

            markReadyAfterSync(
                    newState,
                    nowMs
            );

            return;
        }

        List<SolanaRpcClient.SignatureRecord> chronologicalSignatures =
                new ArrayList<>(
                        fetchResult.signatures()
                );

        Collections.reverse(
                chronologicalSignatures
        );

        List<ParsedTxEnvelope> envelopes =
                new ArrayList<>();

        Set<String> exactFetchPdaAddresses =
                new LinkedHashSet<>();

        Map<String, String> latestRelevantSignatureByPda =
                new LinkedHashMap<>();

        for (SolanaRpcClient.SignatureRecord signatureRecord : chronologicalSignatures) {

            JsonNode transaction =
                    rpcClient.getTransactionJsonParsed(
                            signatureRecord.signature()
                    );

            ParsedTxEnvelope envelope =
                    parseTransactionEnvelope(
                            signatureRecord,
                            transaction
                    );

            envelopes.add(
                    envelope
            );

            if (envelope.parsedInstruction() != null
                    && envelope.parsedInstruction().affectedPdaAddress() != null
                    && envelope.parsedInstruction().relevant()) {
                String changedPda = envelope.parsedInstruction().affectedPdaAddress();
                latestRelevantSignatureByPda.put(changedPda, envelope.signatureRecord().signature());
                exactFetchPdaAddresses.add(changedPda);
            }
        }

        List<PostgresStorageRepository.TxHistoryEntry> txEntries =
                new ArrayList<>();

        List<ShineUsersCodec.UserPdaSnapshot> snapshotsToPersist =
                new ArrayList<>();
        List<ShineUsersCodec.NamespaceSnapshot> namespacesToPersist = new ArrayList<>();

        ShineUsersCodec.EconomyConfigState economyState =
                state.economyConfigState();

        String lastRelevantSignature =
                state.lastRelevantSignature();

        Long lastRelevantSlot =
                state.lastRelevantSlot();

        for (ParsedTxEnvelope envelope : envelopes) {

            ShineUsersCodec.ParsedInstruction parsedInstruction =
                    envelope.parsedInstruction();

            String txKind =
                    parsedInstruction == null
                            ? "failed_or_unavailable"
                            : parsedInstruction.kind().name();

            boolean relevant =
                    false;

            String affectedPdaAddress =
                    null;

            String affectedLogin =
                    null;

            if (parsedInstruction != null) {

                if (parsedInstruction.kind() == ShineUsersCodec.TxKind.INIT_USERS_ECONOMY_CONFIG
                        || parsedInstruction.kind() == ShineUsersCodec.TxKind.UPDATE_USERS_ECONOMY_CONFIG) {
                    economyState =
                            parsedInstruction.economyConfigState();
                }

                if (parsedInstruction.relevant()) {

                    relevant = true;
                    affectedPdaAddress = parsedInstruction.affectedPdaAddress();
                    affectedLogin = parsedInstruction.affectedLogin();

                    lastRelevantSignature = envelope.signatureRecord().signature();
                    lastRelevantSlot = envelope.signatureRecord().slot();


                }
            }

            txEntries.add(
                    new PostgresStorageRepository.TxHistoryEntry(
                            envelope.signatureRecord().signature(),
                            envelope.signatureRecord().slot(),
                            envelope.signatureRecord().blockTime(),
                            txKind,
                            relevant,
                            affectedPdaAddress,
                            affectedLogin,
                            envelope.rawTransactionJson(),
                            nowMs
                    )
            );
        }

        SolanaRpcClient.SignatureRecord newestSeen =
                fetchResult.signatures()
                        .get(0);

        // PDA 1.0 содержит поля, вычисляемые программой и подписанные как единый документ.
        // Поэтому для нового формата не реконструируем байты из instruction args, а читаем
        // фактическое текущее состояние затронутых PDA из Solana.
        if (!exactFetchPdaAddresses.isEmpty()) {
            SolanaRpcClient.AccountBatchResult exactAccounts =
                    rpcClient.getCurrentAccounts(exactFetchPdaAddresses, newestSeen.slot());
            for (ProgramAccountUpdate account : exactAccounts.updates()) {
                String lastSignature = latestRelevantSignatureByPda.getOrDefault(account.address(), "");
                byte[] firstBytes = Base64.getDecoder().decode(account.dataBase64());
                if (firstBytes.length > 2 && firstBytes[0] == 1 && (firstBytes[1] == 0 || firstBytes[1] == 1)) {
                    var ns = ShineUsersCodec.parseNamespaceAccount(account.address(),
                            account.slot(), account.dataBase64(), lastSignature, config.programId());
                    namespacesToPersist.removeIf(existing -> existing.pdaAddress().equals(ns.pdaAddress()));
                    namespacesToPersist.add(ns);
                } else {
                    var snapshot = ShineUsersCodec.parseUserPdaAccount(account.address(),
                            account.slot(), account.dataBase64(), lastSignature);
                    snapshotsToPersist.removeIf(existing -> existing.pdaAddress().equals(snapshot.pdaAddress()));
                    snapshotsToPersist.add(snapshot);
                }
            }
        }

        PostgresStorageRepository.SyncStateSnapshot newState =
                new PostgresStorageRepository.SyncStateSnapshot(
                        "READY",
                        true,
                        nowMs,
                        nowMs,
                        newestSeen.signature(),
                        newestSeen.slot(),
                        lastRelevantSignature,
                        lastRelevantSlot,
                        null,
                        economyState,
                        nowMs
                );

        storage.applyHistoryBatch(
                txEntries,
                snapshotsToPersist,
                namespacesToPersist,
                newState
        );

        log.info(
                "History sync completed. txCount={} relevantCount={} latestSignature={}",
                txEntries.size(),
                snapshotsToPersist.size(),
                newestSeen.signature()
        );

        markReadyAfterSync(
                newState,
                nowMs
        );
    }

    private void runFullSnapshotFallback(
            PostgresStorageRepository.SyncStateSnapshot state,
            SolanaRpcClient.SignatureFetchResult fetchResult,
            long nowMs
    ) throws Exception {

        log.warn(
                "Starting full snapshot fallback because incremental history anchor is unavailable."
        );

        SnapshotResult snapshotResult =
                rpcClient.loadFullSnapshot();

        log.info(
                "Full snapshot downloaded. snapshotSlot={} rawAccounts={}",
                snapshotResult.snapshotSlot(),
                snapshotResult.accounts().size()
        );

        List<ShineUsersCodec.UserPdaSnapshot> currentSnapshots =
                new ArrayList<>();
        List<ShineUsersCodec.NamespaceSnapshot> currentNamespaces = new ArrayList<>();

        int processedAccounts =
                0;

        for (ProgramAccountUpdate account : snapshotResult.accounts()) {

            processedAccounts++;

            try {
                byte[] firstBytes = Base64.getDecoder().decode(account.dataBase64());
                if (firstBytes.length > 2 && firstBytes[0] == 1 && (firstBytes[1] == 0 || firstBytes[1] == 1)) {
                    currentNamespaces.add(ShineUsersCodec.parseNamespaceAccount(
                            account.address(), account.slot(), account.dataBase64(), "", config.programId()));
                } else {
                    currentSnapshots.add(ShineUsersCodec.parseUserPdaAccount(
                            account.address(), account.slot(), account.dataBase64(), ""));
                }
            } catch (Exception ignored) {
            }

            if (processedAccounts == 1
                    || processedAccounts % FULL_SNAPSHOT_PROGRESS_STEP == 0
                    || processedAccounts == snapshotResult.accounts().size()) {
                log.info(
                        "Full snapshot parse progress: {}/{} accounts, {} user PDA snapshots accepted.",
                        processedAccounts,
                        snapshotResult.accounts().size(),
                        currentSnapshots.size()
                );
            }
        }

        String newestSignature =
                fetchResult.signatures().isEmpty()
                        ? state.lastSeenSignature()
                        : fetchResult.signatures().get(0).signature();

        Long newestSlot =
                fetchResult.signatures().isEmpty()
                        ? state.lastSeenSlot()
                        : fetchResult.signatures().get(0).slot();

        PostgresStorageRepository.SyncStateSnapshot newState =
                new PostgresStorageRepository.SyncStateSnapshot(
                        "READY",
                        true,
                        nowMs,
                        nowMs,
                        newestSignature,
                        newestSlot,
                        state.lastRelevantSignature(),
                        state.lastRelevantSlot(),
                        "history_anchor_missing_full_snapshot_fallback",
                        state.economyConfigState(),
                        nowMs
                );

        storage.replaceCurrentFromFullSnapshot(
                currentSnapshots,
                currentNamespaces,
                newState
        );

        log.warn(
                "Full snapshot fallback completed. currentSnapshots={} newestSignature={} newestSlot={}",
                currentSnapshots.size(),
                newestSignature,
                newestSlot
        );
    }

    private void markReadyAfterSync(
            PostgresStorageRepository.SyncStateSnapshot state,
            long nowMs
    ) throws Exception {

        initialSyncCompleted = true;

        if (!readyFuture.isDone()) {
            readyFuture.complete(null);
            log.info(
                    "Sync service entered READY state."
            );
        }

        storage.updateLifecycleState(
                "READY",
                true,
                state.lastError(),
                nowMs,
                nowMs
        );
    }

    private ParsedTxEnvelope parseTransactionEnvelope(
            SolanaRpcClient.SignatureRecord signatureRecord,
            JsonNode transaction
    ) {

        if (signatureRecord.failed()) {
            return new ParsedTxEnvelope(
                    signatureRecord,
                    new ShineUsersCodec.ParsedInstruction(
                            ShineUsersCodec.TxKind.OTHER,
                            false,
                            null,
                            null,
                            null,
                            null
                    ),
                    transaction == null
                            ? "{\"failed\":true,\"error\":" +
                            String.valueOf(signatureRecord.errorJson()) + "}"
                            : transaction.toString()
            );
        }

        if (transaction == null
                || transaction.isNull()) {
            return new ParsedTxEnvelope(
                    signatureRecord,
                    null,
                    "{\"transaction\":null}"
            );
        }

        JsonNode instructions =
                transaction.path("transaction")
                        .path("message")
                        .path("instructions");

        if (instructions.isArray()) {
            for (JsonNode instruction : instructions) {
                ShineUsersCodec.ParsedInstruction parsedInstruction =
                        ShineUsersCodec.parseShineUsersInstruction(
                                instruction,
                                config.programId()
                        );

                if (parsedInstruction != null) {
                    return new ParsedTxEnvelope(
                            signatureRecord,
                            parsedInstruction,
                            transaction.toString()
                    );
                }
            }
        }

        return new ParsedTxEnvelope(
                signatureRecord,
                new ShineUsersCodec.ParsedInstruction(
                        ShineUsersCodec.TxKind.OTHER,
                        false,
                        null,
                        null,
                        null,
                        null
                ),
                transaction.toString()
        );
    }

    @Override
    public void close() {

        if (!closed.compareAndSet(
                false,
                true
        )) {
            return;
        }

        try {
            pollScheduler.shutdownNow();
        } catch (Exception ignored) {
        }

        try {
            webSocketClient.close();
        } catch (Exception ignored) {
        }

        try {
            syncExecutor.shutdownNow();
        } catch (Exception ignored) {
        }

        try {
            rpcClient.close();
        } catch (Exception ignored) {
        }

        try {
            storage.close();
        } catch (Exception ignored) {
        }
    }

    private record ParsedTxEnvelope(
            SolanaRpcClient.SignatureRecord signatureRecord,
            ShineUsersCodec.ParsedInstruction parsedInstruction,
            String rawTransactionJson
    ) {
    }
}
