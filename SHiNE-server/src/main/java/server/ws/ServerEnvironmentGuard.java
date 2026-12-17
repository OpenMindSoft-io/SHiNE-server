package server.ws;

import blockchain.Ans104DataItem;
import blockchain.CoreContentContainer;
import blockchain.CoreContentTransport;
import com.fasterxml.jackson.databind.ObjectMapper;
import shine.db.DbController;
import utils.config.AppConfig;
import utils.config.ServerEnvironment;
import utils.config.SolanaProgramsConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;

/** Проверки до запуска сетевого сервера и фоновых задач. Не удаляет пользовательские данные. */
final class ServerEnvironmentGuard {
    private static final AppConfig CFG = AppConfig.getInstance();
    private static final String APP = ServerEnvironment.PROTOCOL_NAMESPACE;
    private static final String GENESIS = ServerEnvironment.TEST_MODE
        ? "EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG"
        : "5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d";
    private ServerEnvironmentGuard() {}

    static void verifyConfiguration() throws Exception {
        // Не даём устаревшему параметру выбрать другую сеть незаметно.
        String legacy = CFG.getStringOrEmpty("solana.cluster");
        if (!legacy.isEmpty() && !legacy.equals(ServerEnvironment.SOLANA_CLUSTER))
            throw new IllegalStateException("Remove obsolete solana.cluster or set server.testMode correctly");
        String rpc = CFG.getStringOrEmpty("solana.rpcUrl");
        if (!rpc.isEmpty()) verifyRpc(rpc, "solana.rpcUrl");
        if (sync.config.AppConfig.isEnabled(CFG)) {
            var syncConfig = sync.config.AppConfig.fromServerConfig(CFG);
            if (!syncConfig.databaseUrl().equals(CFG.getStringOrEmpty("db.url")))
                throw new IllegalStateException("Solana users sync must use the same runtime database");
            if (!syncConfig.rpcUrl().equals(rpc)) verifyRpc(syncConfig.rpcUrl(), "solana.users.sync.rpcUrl");
            // HTTP equivalent of the WS endpoint must also belong to the same cluster.
            String ws = syncConfig.websocketUrl();
            String http = ws.startsWith("wss://") ? "https://" + ws.substring(6)
                : ws.startsWith("ws://") ? "http://" + ws.substring(5) : "";
            if (http.isEmpty()) throw new IllegalStateException("Invalid Solana users sync WS URL");
            if (!http.equals(syncConfig.rpcUrl()) && !http.equals(rpc)) verifyRpc(http, "solana.users.sync.wsUrl");
        }
        if (ServerEnvironment.TEST_MODE && "SHiNE".equalsIgnoreCase(APP))
            throw new IllegalStateException("Production namespace cannot be used in test mode");
        // New Core discovery uses Protocol, not the legacy App tags. Validate both independent
        // start heights before changing the database; zero is a valid starting point.
        for (String key : List.of("arweave.blocks.sync.startBlockHeight", "arweave.registrations.sync.startBlockHeight")) {
            String value = CFG.getStringOrEmpty(key);
            if (!value.isEmpty() && Long.parseLong(value) < 0)
                throw new IllegalStateException(key + " must be non-negative");
        }
    }

    private static void verifyRpc(String url, String key) throws Exception {
        // Не выводить URL: он может содержать API key.
        try {
            URI uri = URI.create(url);
            var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"getGenesisHash\",\"params\":[]}" )).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || !GENESIS.equals(new ObjectMapper().readTree(response.body()).path("result").asText()))
                throw new IllegalStateException("Wrong Solana genesis hash");
        } catch (Exception e) {
            throw new IllegalStateException("Cannot verify Solana cluster for " + key + "; expected " + ServerEnvironment.SOLANA_CLUSTER);
        }
    }

    /** Existing DB rows were already admitted by the registrar importer. Recheck the
     * historical signer's two signatures, target App/t/Login and persisted identifiers,
     * without requiring a currently unchanged registrar PDA or modifying signed bytes. */
    static void verifyStoredRegistrationCertificate(String login, String dataItemId, byte[] raw,
                                                    byte[] emailHash, byte[] innerSignature) {
        var item = new Ans104DataItem(raw);
        var cert = server.archive.registration.FreeRegistrationCertificateV1.verifyStoredHistorical(raw, item.owner32());
        if (!cert.login().equals(login) || !cert.idBase64Url().equals(dataItemId)
                || !java.util.Arrays.equals(cert.emailSha256(), emailHash)
                || !java.util.Arrays.equals(cert.innerSignature(), innerSignature))
            throw new IllegalArgumentException("Stored registration certificate metadata mismatch");
    }

    static void bindDatabase() throws Exception {
        try (Connection c = DbController.getInstance().getConnection()) {
            c.setAutoCommit(false);
            try (var s = c.createStatement()) {
                // Advisory transaction lock serializes first start of two server processes.
                s.execute("SELECT pg_advisory_xact_lock(5570010)");
                s.execute("CREATE TABLE IF NOT EXISTS shine_runtime_environment (id INTEGER PRIMARY KEY CHECK(id=1), protocol_namespace TEXT NOT NULL)");
                String bound = null;
                try (var rs = s.executeQuery("SELECT protocol_namespace FROM shine_runtime_environment WHERE id=1")) {
                    if (rs.next()) bound = rs.getString(1);
                }
                if (bound != null && !APP.equals(bound)) throw new IllegalStateException("Database belongs to another SHiNE environment: " + bound);
                if (bound == null) {
                    boolean populated;
                    try (var rs = s.executeQuery("SELECT EXISTS(SELECT 1 FROM user_identity_current) OR EXISTS(SELECT 1 FROM blocks_store) OR EXISTS(SELECT 1 FROM solana_user_pda_current) OR EXISTS(SELECT 1 FROM shine_namespace_current) OR EXISTS(SELECT 1 FROM arweave_block_import_queue)")) {
                        rs.next(); populated = rs.getBoolean(1);
                    }
                    if (populated && !"true".equals(CFG.getParam("server.adoptExistingDatabase")))
                        throw new IllegalStateException("Unmarked populated database: use a new database or explicitly audit and adopt it with server.adoptExistingDatabase=true");
                    // Audit signed tags in existing history and staging before recording the environment.
                    for (String table : List.of("blocks", "key_rotation_candidate_blocks", "key_rotation_rebuild_staging", "canonical_rebuild_staging")) {
                        try (var rows = s.executeQuery("SELECT block_bytes FROM " + table)) {
                            while (rows.next()) CoreContentTransport.requireApp(CoreContentContainer.unpack(rows.getBytes(1)).core());
                        }
                    }
                    try (var rows = s.executeQuery("SELECT raw_signed_data_item FROM free_registration_certificate")) {
                        while (rows.next()) {
                            var tags = new Ans104DataItem(rows.getBytes(1)).tags();
                            if (!tags.contains(new Ans104DataItem.Tag("App", APP)) || !tags.contains(new Ans104DataItem.Tag("t","reg")))
                                throw new IllegalStateException("Foreign registration");
                        }
                    }
                    // Old queue may contain legacy App values and old checkpoints; do not adopt silently.
                    try (var rows = s.executeQuery("SELECT 1 FROM arweave_block_import_queue WHERE status='PENDING' LIMIT 1")) {
                        if (rows.next()) throw new IllegalStateException("Unmarked database has pending Arweave imports; audit queue or use a clean database");
                    }
                    try (var ins = c.prepareStatement("INSERT INTO shine_runtime_environment(id, protocol_namespace) VALUES (1, ?)")) {
                        ins.setString(1, APP); ins.executeUpdate();
                    }
                }
                c.commit();
            } catch (Exception e) { c.rollback(); throw e; }
        }
    }
}
