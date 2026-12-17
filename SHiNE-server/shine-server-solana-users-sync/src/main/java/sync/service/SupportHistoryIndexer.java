package sync.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sync.config.AppConfig;
import sync.source.rpc.SolanaRpcClient;
import sync.util.Base58Util;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Независимый журнал финансовой поддержки. Не использует checkpoint синхронизации
 * PDA: он может быть создан из full snapshot и не содержит старых донатов.
 * Обновление журнала и checkpoint выполняются в одной транзакции PostgreSQL.
 */
public final class SupportHistoryIndexer {
    private static final Logger log = LoggerFactory.getLogger(SupportHistoryIndexer.class);
    private static final String STARS_LOG_PREFIX = "Program log: SHINE_STARS_V1|";
    // Адрес программы — только base58: строки «Program log: …», «Program data: …»,
    // «Program return: …» печатает сама программа, и они не должны двигать стек вызовов.
    private static final Pattern INVOKE_LINE =
            Pattern.compile("^Program ([1-9A-HJ-NP-Za-km-z]{32,44}) invoke \\[(\\d+)\\]$");
    private static final Pattern EXIT_LINE =
            Pattern.compile("^Program ([1-9A-HJ-NP-Za-km-z]{32,44}) (?:success|failed: .*)$");
    private final AppConfig config;
    private final String economyPda;
    private final SolanaRpcClient rpc;

    public SupportHistoryIndexer(AppConfig config, String economyPda) {
        this.config = config;
        this.economyPda = economyPda;
        this.rpc = new SolanaRpcClient(config.rpcUrl(), config.programId(), "finalized");
    }

    public void sync() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                config.databaseUrl(), config.databaseUser(), config.databasePassword())) {
            migrate(connection);
            String checkpoint = checkpoint(connection);
            var result = rpc.getSignaturesForAddressSince(economyPda, checkpoint);
            if (checkpoint != null && !result.anchorFound()) {
                throw new IllegalStateException("Support history checkpoint not found by RPC: " + checkpoint
                        + ". Use archival Helius RPC; checkpoint will NOT be skipped.");
            }
            List<SolanaRpcClient.SignatureRecord> signatures = new ArrayList<>(result.signatures());
            Collections.reverse(signatures);
            int indexed = 0;
            for (var signature : signatures) {
                // Ошибочные транзакции не содержат успешных переводов; checkpoint всё равно сдвигаем.
                JsonNode transaction = signature.failed() ? null : rpc.getTransactionJsonParsed(signature.signature());
                if (!signature.failed() && transaction == null) {
                    throw new IllegalStateException("Historical transaction unavailable: " + signature.signature()
                            + ". An archival RPC is required, checkpoint unchanged.");
                }
                List<SupportEvent> events = signature.failed() ? List.of()
                        : decodeTransaction(transaction, config.programId());
                connection.setAutoCommit(false);
                try {
                    for (SupportEvent event : events) {
                        // Счётчики изменяются только при действительно новой записи журнала.
                        // Повторная обработка одной инструкции не может удвоить суммы.
                        if (insert(connection, signature, event)) {
                            incrementUserStats(connection, event);
                            incrementContentSupportTotals(connection, event);
                            indexed++;
                        }
                    }
                    try (PreparedStatement stmt = connection.prepareStatement(
                            "UPDATE solana_support_sync_state SET last_signature=?, last_slot=?, updated_at=now() WHERE id=1")) {
                        stmt.setString(1, signature.signature());
                        stmt.setLong(2, signature.slot());
                        stmt.executeUpdate();
                    }
                    connection.commit();
                } catch (Exception failure) {
                    connection.rollback();
                    throw failure;
                } finally {
                    connection.setAutoCommit(true);
                }
            }
            // Признак готовности устанавливается только после полного успешного прохода.
            // После аварии на середине истории публичные нули не показываем.
            try (PreparedStatement ready = connection.prepareStatement(
                    "UPDATE solana_support_sync_state SET history_complete=TRUE WHERE id=1")) {
                ready.executeUpdate();
            }
            log.info("Support history synchronized: scanned={} newEvents={} checkpoint={}",
                    signatures.size(), indexed, signatures.isEmpty() ? checkpoint : signatures.get(signatures.size()-1).signature());
        }
    }

    private static String checkpoint(Connection c) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                "SELECT last_signature FROM solana_support_sync_state WHERE id=1")) {
            if (!r.next()) throw new SQLException("Support checkpoint missing");
            return r.getString(1);
        }
    }

    private static void migrate(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.executeUpdate("CREATE TABLE IF NOT EXISTS solana_support_sync_state (" +
                    "id INT PRIMARY KEY CHECK(id=1), last_signature TEXT, last_slot BIGINT, updated_at TIMESTAMPTZ NOT NULL DEFAULT now())");
            s.executeUpdate("INSERT INTO solana_support_sync_state(id) VALUES(1) ON CONFLICT DO NOTHING");
            s.executeUpdate("ALTER TABLE solana_support_sync_state ADD COLUMN IF NOT EXISTS stats_cache_ready BOOLEAN NOT NULL DEFAULT FALSE");
            s.executeUpdate("ALTER TABLE solana_support_sync_state ADD COLUMN IF NOT EXISTS history_complete BOOLEAN NOT NULL DEFAULT FALSE");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS solana_support_user_stats (" +
                    "normalized_login TEXT PRIMARY KEY, " +
                    "support_sent NUMERIC(20,0) NOT NULL DEFAULT 0, " +
                    "support_received NUMERIC(20,0) NOT NULL DEFAULT 0, " +
                    "dao_direct NUMERIC(20,0) NOT NULL DEFAULT 0)");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS solana_support_transfers (" +
                    "signature TEXT NOT NULL, instruction_index INT NOT NULL, slot BIGINT NOT NULL, " +
                    "block_time BIGINT, kind TEXT NOT NULL, sender_login TEXT NOT NULL, recipient_login TEXT, " +
                    "amount_lamports NUMERIC(20,0) NOT NULL, recipient_lamports NUMERIC(20,0) NOT NULL, " +
                    "inflow_lamports NUMERIC(20,0) NOT NULL, " +
                    "amount_star_cents NUMERIC(20,0) NOT NULL, recipient_star_cents NUMERIC(20,0) NOT NULL, dao_star_cents NUMERIC(20,0) NOT NULL, target_type SMALLINT NOT NULL, " +
                    "channel_block_number NUMERIC(20,0), channel_block_hash TEXT, " +
                    "message_block_number NUMERIC(20,0), message_block_hash TEXT, " +
                    "PRIMARY KEY(signature, instruction_index))");
            // Существующая t2/test БД могла содержать legacy-таблицу без Stars-полей.
            // CREATE TABLE IF NOT EXISTS её не меняет, поэтому мигрируем добавленные поля отдельно.
            s.executeUpdate("ALTER TABLE solana_support_transfers ADD COLUMN IF NOT EXISTS amount_star_cents NUMERIC(20,0) NOT NULL DEFAULT 0");
            s.executeUpdate("ALTER TABLE solana_support_transfers ADD COLUMN IF NOT EXISTS recipient_star_cents NUMERIC(20,0) NOT NULL DEFAULT 0");
            s.executeUpdate("ALTER TABLE solana_support_transfers ADD COLUMN IF NOT EXISTS dao_star_cents NUMERIC(20,0) NOT NULL DEFAULT 0");
            s.executeUpdate("ALTER TABLE solana_support_transfers ADD COLUMN IF NOT EXISTS target_type SMALLINT NOT NULL DEFAULT 0");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS solana_support_content_totals (target_type SMALLINT NOT NULL, channel_block_number NUMERIC(20,0) NOT NULL, channel_block_hash TEXT NOT NULL, message_block_number NUMERIC(20,0), message_block_hash TEXT, amount_star_cents NUMERIC(20,0) NOT NULL DEFAULT 0, PRIMARY KEY(target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash))");
            s.executeUpdate("CREATE INDEX IF NOT EXISTS solana_support_by_channel ON solana_support_transfers(channel_block_hash, channel_block_number)");
            s.executeUpdate("CREATE INDEX IF NOT EXISTS solana_support_by_message ON solana_support_transfers(message_block_hash, message_block_number)");
            s.executeUpdate("CREATE INDEX IF NOT EXISTS solana_support_by_sender ON solana_support_transfers(sender_login)");
            s.executeUpdate("CREATE INDEX IF NOT EXISTS solana_support_by_recipient ON solana_support_transfers(recipient_login)");
            s.executeUpdate("CREATE INDEX IF NOT EXISTS solana_support_by_message_target ON solana_support_transfers(channel_block_number, channel_block_hash, message_block_number, message_block_hash) WHERE kind='USER' AND target_type=2");
            // Старые view могли иметь колонки received_lamports; OR REPLACE не меняет их имена.
            s.executeUpdate("DROP VIEW IF EXISTS solana_support_channel_totals");
            s.executeUpdate("DROP VIEW IF EXISTS solana_support_message_totals");
            s.executeUpdate("CREATE OR REPLACE VIEW solana_support_channel_totals AS SELECT channel_block_number, channel_block_hash, " +
                    "SUM(amount_star_cents) AS received_star_cents, COUNT(*) AS transfers FROM solana_support_transfers " +
                    "WHERE kind='USER' AND target_type IN (1,2) GROUP BY channel_block_number, channel_block_hash");
            s.executeUpdate("CREATE OR REPLACE VIEW solana_support_message_totals AS SELECT channel_block_number, channel_block_hash, " +
                    "message_block_number, message_block_hash, SUM(amount_star_cents) AS received_star_cents, COUNT(*) AS transfers " +
                    "FROM solana_support_transfers WHERE kind='USER' AND target_type=2 " +
                    "GROUP BY channel_block_number, channel_block_hash, message_block_number, message_block_hash");
            // Пересобираем проекции по полной сумме, направленной получателю до удержания комиссии DAO.
            s.executeUpdate("DELETE FROM solana_support_content_totals");
            s.executeUpdate("INSERT INTO solana_support_content_totals(target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash,amount_star_cents) SELECT target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash,SUM(amount_star_cents) FROM solana_support_transfers WHERE kind='USER' AND target_type IN (1,2) GROUP BY target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash");
        }
        backfillUserStats(c);
    }

    /** For clean test deployment only; aggregates v2 Stars events, NEVER legacy lamports. */
    private static void backfillUserStats(Connection c) throws SQLException {
        boolean previousAutocommit = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            boolean ready;
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                    "SELECT stats_cache_ready FROM solana_support_sync_state WHERE id=1 FOR UPDATE")) {
                if (!r.next()) throw new SQLException("Support sync state missing");
                ready = r.getBoolean(1);
            }
            if (!ready) {
                try (Statement s = c.createStatement()) {
                    s.executeUpdate("DELETE FROM solana_support_user_stats");
                    s.executeUpdate("""
                        INSERT INTO solana_support_user_stats(normalized_login, support_sent, support_received, dao_direct)
                        SELECT lower(btrim(login)), SUM(sent), SUM(received), SUM(direct)
                        FROM (
                          SELECT sender_login AS login,
                            CASE WHEN kind='USER' THEN amount_star_cents ELSE 0 END AS sent,
                            0::NUMERIC AS received,
                            CASE WHEN kind='DAO' THEN amount_star_cents ELSE 0 END AS direct
                          FROM solana_support_transfers
                          UNION ALL
                          SELECT recipient_login AS login, 0::NUMERIC AS sent,
                            amount_star_cents AS received, 0::NUMERIC AS direct
                          FROM solana_support_transfers WHERE kind='USER'
                        ) history
                        GROUP BY lower(btrim(login))
                        """);
                    s.executeUpdate("UPDATE solana_support_sync_state SET stats_cache_ready=TRUE WHERE id=1");
                }
                log.info("Support user statistics cache initialized from transaction history");
            }
            c.commit();
        } catch (SQLException failure) {
            c.rollback();
            throw failure;
        } finally {
            c.setAutoCommit(previousAutocommit);
        }
    }

    /** Чистая функция: одинаковая раскладка используется в SQL-агрегаторе и тестах. */
    public static List<UserStatsIncrement> userStatsIncrements(SupportEvent event) {
        if ("USER".equals(event.kind())) {
            return List.of(
                    new UserStatsIncrement(event.sender(), event.stars(), BigInteger.ZERO, BigInteger.ZERO),
                    new UserStatsIncrement(event.recipient(), BigInteger.ZERO, event.stars(), BigInteger.ZERO));
        }
        if ("DAO".equals(event.kind())) {
            return List.of(new UserStatsIncrement(event.sender(), BigInteger.ZERO, BigInteger.ZERO, event.stars()));
        }
        throw new IllegalArgumentException("Unknown support event kind");
    }

    public record UserStatsIncrement(String login, BigInteger sent, BigInteger received, BigInteger direct) {}

    /** Atomically update both participants after inserting the unique event. */
    private static void incrementUserStats(Connection c, SupportEvent event) throws SQLException {
        for (UserStatsIncrement delta : userStatsIncrements(event)) {
            addUserStats(c, delta.login(), delta.sent(), delta.received(), delta.direct());
        }
    }

    private static void incrementContentSupportTotals(Connection c, SupportEvent event) throws SQLException {
        if (!"USER".equals(event.kind()) || event.target() == 0) return;
        try (PreparedStatement p = c.prepareStatement("""
                INSERT INTO solana_support_content_totals(target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash,amount_star_cents)
                VALUES(?,?,?,?,?,?) ON CONFLICT(target_type,channel_block_number,channel_block_hash,message_block_number,message_block_hash)
                DO UPDATE SET amount_star_cents=solana_support_content_totals.amount_star_cents+EXCLUDED.amount_star_cents
                """)) {
            p.setInt(1, event.target());
            p.setBigDecimal(2, new java.math.BigDecimal(event.channelNumber()));
            p.setString(3, event.channelHash());
            if (event.messageNumber() == null) p.setNull(4, Types.NUMERIC); else p.setBigDecimal(4, new java.math.BigDecimal(event.messageNumber()));
            p.setString(5, event.messageHash());
            p.setBigDecimal(6, new java.math.BigDecimal(event.stars()));
            p.executeUpdate();
        }
    }

    private static void addUserStats(Connection c, String login, BigInteger sent, BigInteger received, BigInteger direct)
            throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO solana_support_user_stats(normalized_login, support_sent, support_received, dao_direct)
                VALUES (lower(btrim(?)), ?, ?, ?)
                ON CONFLICT (normalized_login) DO UPDATE SET
                  support_sent=solana_support_user_stats.support_sent+EXCLUDED.support_sent,
                  support_received=solana_support_user_stats.support_received+EXCLUDED.support_received,
                  dao_direct=solana_support_user_stats.dao_direct+EXCLUDED.dao_direct
                """)) {
            s.setString(1, login);
            s.setBigDecimal(2, new java.math.BigDecimal(sent));
            s.setBigDecimal(3, new java.math.BigDecimal(received));
            s.setBigDecimal(4, new java.math.BigDecimal(direct));
            s.executeUpdate();
        }
    }

    private static boolean insert(Connection c, SolanaRpcClient.SignatureRecord signature, SupportEvent event) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("INSERT INTO solana_support_transfers (" +
                "signature,instruction_index,slot,block_time,kind,sender_login,recipient_login,amount_lamports," +
                "recipient_lamports,inflow_lamports,amount_star_cents,recipient_star_cents,dao_star_cents,target_type,channel_block_number,channel_block_hash," +
                "message_block_number,message_block_hash) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING")) {
            s.setString(1, signature.signature());
            s.setInt(2, event.index());
            s.setLong(3, signature.slot());
            if (signature.blockTime() == null) s.setNull(4, Types.BIGINT); else s.setLong(4, signature.blockTime());
            s.setString(5, event.kind());
            s.setString(6, event.sender());
            s.setString(7, event.recipient());
            s.setBigDecimal(8, new java.math.BigDecimal(event.amount()));
            s.setBigDecimal(9, new java.math.BigDecimal(event.recipientAmount()));
            s.setBigDecimal(10, new java.math.BigDecimal(event.inflowAmount()));
            s.setBigDecimal(11, new java.math.BigDecimal(event.stars()));
            s.setBigDecimal(12, new java.math.BigDecimal(event.recipientStars()));
            s.setBigDecimal(13, new java.math.BigDecimal(event.daoStars()));
            s.setInt(14, event.target());
            if (event.channelNumber() == null) s.setNull(15, Types.NUMERIC); else s.setBigDecimal(15, new java.math.BigDecimal(event.channelNumber()));
            s.setString(16, event.channelHash());
            if (event.messageNumber() == null) s.setNull(17, Types.NUMERIC); else s.setBigDecimal(17, new java.math.BigDecimal(event.messageNumber()));
            s.setString(18, event.messageHash());
            return s.executeUpdate() == 1;
        }
    }

    /**
     * События Stars обязательны для новых инструкций. Данные старой тестовой
     * программы (до Stars) пропускаем только если у них нет формата новых
     * параметров И нет событий SHINE_STARS_V1. Такая история не мигрируется.
     */
    public static List<SupportEvent> decodeTransaction(JsonNode transaction, String programId) {
        if (transaction.path("meta").hasNonNull("err")) return List.of();
        JsonNode instructions = transaction.path("transaction").path("message").path("instructions");
        if (!instructions.isArray()) throw new IllegalArgumentException("Transaction instructions missing");
        JsonNode logs = transaction.path("meta").path("logMessages");
        Map<String, Integer> counts = topLevelStarsEvents(logs, programId);
        boolean hasStarsEvent = !counts.isEmpty();
        List<SupportEvent> result = new ArrayList<>();
        for (int index = 0; index < instructions.size(); index++) {
            JsonNode instruction = instructions.get(index);
            if (!programId.equals(instruction.path("programId").asText())) continue;
            String encoded = instruction.path("data").asText("");
            if (encoded.isBlank()) continue;
            byte[] bytes = Base58Util.decode(encoded);
            if (bytes.length == 0 || ((bytes[0] & 0xff) != 9 && (bytes[0] & 0xff) != 10)) continue;
            try {
                result.add(decodeInstruction(bytes, index));
            } catch (RuntimeException malformed) {
                if (hasStarsEvent) throw malformed;
                // Историческая инструкция тестового контракта: количество Stars
                // отсутствует, поэтому в новую историю её не включаем.
            }
        }
        // Если новая инструкция была, но событие пропало, НЕ включаем её в историю
        // и НЕ продвигаем checkpoint. Это ошибка RPC/индексатора.
        if (!result.isEmpty() && !logs.isArray()) throw new IllegalArgumentException("Stars event logs missing");
        for (SupportEvent event : result) {
            String payload = event.kind() + "|" + event.sender() + "|" +
                    (event.recipient() == null ? "-" : event.recipient()) + "|" +
                    event.amount() + "|" + event.stars() + "|" + event.recipientStars() + "|" + event.daoStars();
            int count = counts.getOrDefault(payload, 0);
            if (count == 0) throw new IllegalArgumentException("Missing verified Stars event: " + payload);
            counts.put(payload, count - 1);
        }
        if (counts.values().stream().anyMatch(v -> v != 0)) {
            throw new IllegalArgumentException("Unmatched SHINE_STARS_V1 events in transaction");
        }
        return result;
    }

    /**
     * События SHINE_STARS_V1, напечатанные самой программой {@code programId}, вызванной
     * инструкцией верхнего уровня (глубина 1): только с такими инструкциями индексатор их и
     * сверяет. Строки других программ (Memo, чужой msg!) и вызовы shine_users через CPI не
     * учитываются: иначе любой мог бы добавить в транзакцию с economy PDA «лишнее» событие и
     * навсегда остановить индексатор ошибкой несовпадения.
     */
    private static Map<String, Integer> topLevelStarsEvents(JsonNode logs, String programId) {
        Map<String, Integer> counts = new HashMap<>();
        if (!logs.isArray()) return counts;
        Deque<String> callStack = new ArrayDeque<>();
        for (JsonNode line : logs) {
            String msg = line.asText("");
            Matcher invoke = INVOKE_LINE.matcher(msg);
            if (invoke.matches()) {
                callStack.push(invoke.group(1));
            } else if (EXIT_LINE.matcher(msg).matches()) {
                callStack.poll();
            } else if (msg.startsWith(STARS_LOG_PREFIX)
                    && callStack.size() == 1 && programId.equals(callStack.peek())) {
                counts.merge(msg.substring(STARS_LOG_PREFIX.length()), 1, Integer::sum);
            }
        }
        return counts;
    }

    public static SupportEvent decodeInstruction(byte[] bytes, int index) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int ix = b.get() & 255;
        if (ix != 9 && ix != 10) throw new IllegalArgumentException("Not a support instruction");
        String sender = readLogin(b);
        String recipient = ix == 9 ? readLogin(b) : null;
        BigInteger amount = readUnsigned64(b);
        BigInteger stars = readUnsigned64(b);
        if (stars.compareTo(BigInteger.TEN) < 0) throw new IllegalArgumentException("Stars minimum 0.10");
        if (amount.signum() <= 0) throw new IllegalArgumentException("Invalid amount");
        int target = ix == 9 ? (b.get() & 255) : 0;
        String channelNumber = null, messageNumber = null, channelHash = null, messageHash = null;
        if (target == 1 || target == 2) {
            channelNumber = readUnsigned64(b).toString();
            byte[] hash = new byte[32]; b.get(hash); channelHash = HexFormat.of().formatHex(hash);
        }
        if (target == 2) {
            messageNumber = readUnsigned64(b).toString();
            byte[] hash = new byte[32]; b.get(hash); messageHash = HexFormat.of().formatHex(hash);
        }
        if (target > 2 || b.hasRemaining()) throw new IllegalArgumentException("Malformed support instruction");
        if (ix == 9 && sender.equals(recipient)) {
            throw new IllegalArgumentException("Invalid support split or self-support");
        }
        BigInteger inflow = ix == 9 ? amount.add(BigInteger.valueOf(9)).divide(BigInteger.TEN) : amount;
        BigInteger daoStars = ix == 9 ? stars.add(BigInteger.valueOf(9)).divide(BigInteger.TEN) : stars;
        BigInteger recipientStars = ix == 9 ? stars.subtract(daoStars) : BigInteger.ZERO;
        BigInteger received = ix == 9 ? amount.subtract(inflow) : BigInteger.ZERO;
        return new SupportEvent(index, ix == 9 ? "USER" : "DAO", sender, recipient,
                amount, received, inflow, stars, recipientStars, daoStars, target, channelNumber, channelHash, messageNumber, messageHash);
    }

    private static String readLogin(ByteBuffer b) {
        int length = b.get() & 255;
        if (length == 0 || length > b.remaining()) throw new IllegalArgumentException("Invalid login length");
        byte[] str = new byte[length]; b.get(str);
        return new String(str, StandardCharsets.UTF_8);
    }

    private static BigInteger readUnsigned64(ByteBuffer b) {
        long value = b.getLong();
        return new BigInteger(Long.toUnsignedString(value));
    }

    public record SupportEvent(int index, String kind, String sender, String recipient,
            BigInteger amount, BigInteger recipientAmount, BigInteger inflowAmount,
            BigInteger stars, BigInteger recipientStars, BigInteger daoStars, int target,
            String channelNumber, String channelHash, String messageNumber, String messageHash) {}
}
