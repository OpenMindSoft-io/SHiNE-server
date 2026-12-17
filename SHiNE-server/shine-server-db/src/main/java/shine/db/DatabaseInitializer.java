package shine.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * PostgreSQL runtime schema bootstrapper for SHiNE server.
 */
public final class DatabaseInitializer {

    public static final String DB_SCHEMA_VERSION_TABLE = "db_schema_version";
    public static final String DB_FORMAT_MARKER_TABLE = "shine_database_metadata";
    public static final String DB_FORMAT_MARKER = "SHiNE_DB_V2";
    public static final int DB_FORMAT_VERSION = 2;
    public static final int SCHEMA_VERSION_1 = 1;
    public static final int SCHEMA_VERSION_31 = 31;
    public static final int SCHEMA_VERSION_32 = 32;
    public static final int SCHEMA_VERSION_33 = 33;
    public static final int SCHEMA_VERSION_34 = 34;
    public static final int SCHEMA_VERSION_35 = 35;
    public static final int SCHEMA_VERSION_36 = 36;
    public static final int SCHEMA_VERSION_37 = 37;
    public static final int SCHEMA_VERSION_38 = 38;
    public static final int SCHEMA_VERSION_39 = 39;
    public static final int SCHEMA_VERSION_40 = 40;
    public static final int SCHEMA_VERSION_41 = 41;
    public static final int SCHEMA_VERSION_42 = 42;
    public static final int SCHEMA_VERSION_43 = 43;
    public static final int SCHEMA_VERSION_44 = 44;
    public static final int SCHEMA_VERSION_45 = 45;
    public static final int SCHEMA_VERSION_46 = 46;
    public static final int SCHEMA_VERSION_47 = 47;
    public static final int SCHEMA_VERSION_48 = 48;
    public static final int SCHEMA_VERSION_49 = 49;
    public static final int SCHEMA_VERSION_50 = 50;
    public static final int SCHEMA_VERSION_51 = 51;
    public static final int SCHEMA_VERSION_53 = 53;
    public static final String POSTGRES_SCHEMA_RESOURCE = "postgres/schema_v1.sql";
    public static final String POSTGRES_MIGRATION_V31_RESOURCE = "postgres/migration_v31.sql";
    public static final String POSTGRES_MIGRATION_V32_RESOURCE = "postgres/migration_v32.sql";
    public static final String POSTGRES_MIGRATION_V33_RESOURCE = "postgres/migration_v33.sql";
    public static final String POSTGRES_MIGRATION_V34_RESOURCE = "postgres/migration_v34.sql";
    public static final String POSTGRES_MIGRATION_V35_RESOURCE = "postgres/migration_v35.sql";
    public static final String POSTGRES_MIGRATION_V36_RESOURCE = "postgres/migration_v36.sql";
    public static final String POSTGRES_MIGRATION_V37_RESOURCE = "postgres/migration_v37.sql";
    public static final String POSTGRES_MIGRATION_V38_RESOURCE = "postgres/migration_v38.sql";
    public static final String POSTGRES_MIGRATION_V39_RESOURCE = "postgres/migration_v39.sql";
    public static final String POSTGRES_MIGRATION_V40_RESOURCE = "postgres/migration_v40.sql";
    public static final String POSTGRES_MIGRATION_V41_RESOURCE = "postgres/migration_v41.sql";
    public static final String POSTGRES_MIGRATION_V42_RESOURCE = "postgres/migration_v42.sql";
    public static final String POSTGRES_MIGRATION_V43_RESOURCE = "postgres/migration_v43.sql";
    public static final String POSTGRES_MIGRATION_V44_RESOURCE = "postgres/migration_v44.sql";
    public static final String POSTGRES_MIGRATION_V45_RESOURCE = "postgres/migration_v45.sql";
    public static final String POSTGRES_MIGRATION_V46_RESOURCE = "postgres/migration_v46.sql";
    public static final String POSTGRES_MIGRATION_V47_RESOURCE = "postgres/migration_v47.sql";
    public static final String POSTGRES_MIGRATION_V49_RESOURCE = "postgres/migration_v49.sql";
    public static final String POSTGRES_MIGRATION_V48_RESOURCE = "postgres/migration_v48.sql";
    public static final String POSTGRES_MIGRATION_V50_RESOURCE = "postgres/migration_v50.sql";
    public static final String POSTGRES_MIGRATION_V51_RESOURCE = "postgres/migration_v51.sql";

    private DatabaseInitializer() {}

    public static final short TEXT_POST = 10;
    public static final short TEXT_EDIT_POST = 11;
    public static final short TEXT_REPLY = 20;
    public static final short TEXT_EDIT_REPLY = 21;
    public static final short TEXT_RATING = 30;
    public static final short TEXT_REPOST = 50;
    public static final short TEXT_CHANNEL_META = 90;
    public static final short TEXT_CHANNEL_DELETE = 92;
    public static final short TEXT_ENTRYPOINT = 100;
    public static final short TEXT_EXERCISE = 110;
    public static final short TEXT_SERVICE = 120;
    public static final short TEXT_COURSE = 130;

    public static final short REACTION_LIKE = 1;
    public static final short REACTION_UNLIKE = 2;

    public static final short CONNECTION_CLOSE_FRIEND   = 10;
    public static final short CONNECTION_UNCLOSE_FRIEND = 11;

    public static final short CONNECTION_FRIEND   = 14;
    public static final short CONNECTION_UNFRIEND = 15;

    public static final short CONNECTION_CONTACT    = 20;
    public static final short CONNECTION_UNCONTACT  = 21;

    // FOLLOW на публичный канал используется; user-to-user FOLLOW legacy. DO NOT REMOVE.
    public static final short CONNECTION_FOLLOW     = 30;
    public static final short CONNECTION_UNFOLLOW   = 31;

    // Родственные связи пока не используются в UI. DO NOT REMOVE.
    public static final short CONNECTION_SPOUSE     = 40;
    public static final short CONNECTION_UNSPOUSE   = 41;

    public static final short CONNECTION_PARENT     = 50;
    public static final short CONNECTION_UNPARENT   = 51;

    public static final short CONNECTION_CHILD      = 52;
    public static final short CONNECTION_UNCHILD    = 53;

    public static final short CONNECTION_SIBLING    = 54;
    public static final short CONNECTION_UNSIBLING  = 55;

    // Legacy 60/61: новый UI не использует. DO NOT REMOVE.
    public static final short CONNECTION_KNOWN_PERSON    = 60;
    public static final short CONNECTION_UNKNOWN_PERSON  = 61;

    public static final short CONNECTION_SHINE_CONFIRMED   = 70;
    public static final short CONNECTION_SHINE_UNCONFIRMED = 71;

    // Пока не используется в UI. DO NOT REMOVE.
    public static final short CONNECTION_SHINE_SEEN   = 74;
    public static final short CONNECTION_SHINE_UNSEEN = 75;

    public static final short CONNECTION_OFFICIAL_ACCOUNT_CONFIRMED   = 80;
    public static final short CONNECTION_OFFICIAL_ACCOUNT_UNCONFIRMED = 81;

    /** Проверку сертификата выполняет серверный модуль регистрации без циклической зависимости DB -> archive. */
    @FunctionalInterface
    public interface RegistrationCertificateAudit {
        void verify(String login, String dataItemId, byte[] raw, byte[] emailHash, byte[] innerSignature)
                throws Exception;
    }

    public static void ensurePostgresSchemaInitialized(String jdbcUrl, String user, String password) throws SQLException {
        ensurePostgresSchemaInitialized(jdbcUrl, user, password, null);
    }

    public static void ensurePostgresSchemaInitialized(String jdbcUrl,
                                                       String user,
                                                       String password,
                                                       RegistrationCertificateAudit certificateAudit) throws SQLException {
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("PostgreSQL JDBC driver not found", e);
        }

        try (Connection conn = openConnection(jdbcUrl, user, password)) {
            boolean markerTableExists = postgresTableExists(conn, DB_FORMAT_MARKER_TABLE);
            boolean schemaVersionTableExists = postgresTableExists(conn, DB_SCHEMA_VERSION_TABLE);

            if (!markerTableExists) {
                if (schemaVersionTableExists || currentSchemaHasBaseTables(conn)) {
                    throw new SQLException(
                            "Legacy/non-v2 SHiNE PostgreSQL database detected. "
                                    + "Stage 2 requires an empty database initialized as " + DB_FORMAT_MARKER
                                    + "; automatic migration from the old database is intentionally disabled.");
                }
                runSqlScript(conn, POSTGRES_SCHEMA_RESOURCE);
                markerTableExists = postgresTableExists(conn, DB_FORMAT_MARKER_TABLE);
                schemaVersionTableExists = postgresTableExists(conn, DB_SCHEMA_VERSION_TABLE);
            }

            if (!markerTableExists || !schemaVersionTableExists) {
                throw new SQLException(
                        "Invalid SHiNE PostgreSQL database: required v2 metadata/schema tables are missing.");
            }

            validateDatabaseFormatV2(conn);
            int currentVersion = readCurrentSchemaVersion(conn);
            if (currentVersion == 30) {
                runSqlScript(conn, POSTGRES_MIGRATION_V31_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_31) {
                runSqlScript(conn, POSTGRES_MIGRATION_V32_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_32) {
                runSqlScript(conn, POSTGRES_MIGRATION_V33_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_33) {
                runSqlScript(conn, POSTGRES_MIGRATION_V34_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_34) {
                runSqlScript(conn, POSTGRES_MIGRATION_V35_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_35) {
                runSqlScript(conn, POSTGRES_MIGRATION_V36_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_36) {
                runSqlScript(conn, POSTGRES_MIGRATION_V37_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_37) {
                runSqlScript(conn, POSTGRES_MIGRATION_V38_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_38) {
                runSqlScript(conn, POSTGRES_MIGRATION_V39_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_39) {
                runSqlScript(conn, POSTGRES_MIGRATION_V40_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_40) {
                runSqlScript(conn, POSTGRES_MIGRATION_V41_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_41) {
                runSqlScript(conn, POSTGRES_MIGRATION_V42_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_42) {
                runSqlScript(conn, POSTGRES_MIGRATION_V43_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_43) {
                runSqlScript(conn, POSTGRES_MIGRATION_V44_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_44) {
                runSqlScript(conn, POSTGRES_MIGRATION_V45_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_45) {
                runSqlScript(conn, POSTGRES_MIGRATION_V46_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_46) {
                runSqlScript(conn, POSTGRES_MIGRATION_V47_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_47) {
                runSqlScript(conn, POSTGRES_MIGRATION_V48_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_48) {
                runSqlScript(conn, POSTGRES_MIGRATION_V49_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_49) {
                runSqlScript(conn, POSTGRES_MIGRATION_V50_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_50) {
                runSqlScript(conn, POSTGRES_MIGRATION_V51_RESOURCE);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion == SCHEMA_VERSION_51 || currentVersion == 52) {
                migrateCoreData(conn, certificateAudit);
                currentVersion = readCurrentSchemaVersion(conn);
            }
            if (currentVersion != SCHEMA_VERSION_53) {
                throw new SQLException(
                        "Unsupported SHiNE DB v2 schema version: expected 53, found " + currentVersion);
            }
            normalizeBlockchainStateKeysToBase64(conn);
        }
    }

    /** v51 -> v53 atomic: a failed check/DDL never commits the public reset. */
    private static void migrateCoreData(Connection conn, RegistrationCertificateAudit certificateAudit) throws SQLException {
        boolean oldAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            try (Statement st = conn.createStatement()) {
                st.execute("SELECT pg_advisory_xact_lock(5570010)");
            }
            int version = readCurrentSchemaVersion(conn);
            if (version == SCHEMA_VERSION_53) {
                conn.commit();
                return;
            }
            if (version != SCHEMA_VERSION_51 && version != 52)
                throw new SQLException("Expected v51 or v52 before Core/Data migration");
            boolean testMode = utils.config.ServerEnvironment.TEST_MODE;
            String namespace = utils.config.ServerEnvironment.PROTOCOL_NAMESPACE;
            if (testMode && "SHiNE".equalsIgnoreCase(namespace))
                throw new SQLException("Production namespace cannot be used in test mode");
            boolean resetAllowed = "yes".equals(System.getenv("SHINE_ALLOW_PUBLIC_RESET"))
                    || (testMode && "yes".equals(System.getenv("SHINE_RESET_TEST5511")));
            boolean adopt = "true".equals(utils.config.AppConfig.getInstance().getParam("server.adoptExistingDatabase"));
            setMigrationSetting(conn, "shine.legacy_namespace", testMode ? "test5570" : "SHiNE");
            setMigrationSetting(conn, "shine.protocol_namespace", namespace);
            setMigrationSetting(conn, "shine.allow_public_reset", resetAllowed ? "yes" : "no");
            setMigrationSetting(conn, "shine.adopt_existing_database", adopt ? "yes" : "no");

            // Stop the deployment before DELETE if any already accepted certificate is invalid
            // in the new namespace. The original signed bytes and Arweave IDs are never changed.
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                     SELECT login, data_item_id, raw_signed_data_item, email_sha256, inner_signature
                     FROM free_registration_certificate
                     """)) {
                while (rs.next()) {
                    if (certificateAudit == null)
                        throw new SQLException("Registration certificate audit is required for Core/Data migration");
                    try {
                        certificateAudit.verify(rs.getString(1), rs.getString(2), rs.getBytes(3), rs.getBytes(4), rs.getBytes(5));
                    } catch (Exception e) {
                        throw new SQLException("Incompatible stored registration certificate: " + rs.getString(2), e);
                    }
                }
            }
            setMigrationSetting(conn, "shine.certificates_verified", "yes");
            if (version == SCHEMA_VERSION_51)
                runTransactionalMigration(conn, "postgres/migration_v52.sql");
            runTransactionalMigration(conn, "postgres/migration_v53.sql");
            if (readCurrentSchemaVersion(conn) != SCHEMA_VERSION_53)
                throw new SQLException("Core/Data migration did not reach v53");
            normalizeBlockchainStateKeysToBase64(conn);
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(oldAutoCommit);
        }
    }

    private static void setMigrationSetting(Connection conn, String key, String value) throws SQLException {
        try (var st = conn.prepareStatement("SELECT set_config(?, ?, true)")) {
            st.setString(1, key);
            st.setString(2, value);
            st.execute();
        }
    }

    /** Only v52/v53 resources: their transaction is owned by migrateCoreData. */
    private static void runTransactionalMigration(Connection conn, String resourcePath) throws SQLException {
        try (Statement st = conn.createStatement()) {
            for (String sql : splitSqlStatements(loadClasspathResource(resourcePath))) {
                if (!sql.isBlank()) st.execute(sql.trim());
            }
        }
    }

    private static Connection openConnection(String jdbcUrl, String user, String password) throws SQLException {
        if (user == null || user.isBlank()) {
            return DriverManager.getConnection(jdbcUrl);
        }
        return DriverManager.getConnection(jdbcUrl, user, password == null ? "" : password);
    }

    private static boolean postgresTableExists(Connection conn, String tableName) throws SQLException {
        String sql = """
            SELECT EXISTS (
                SELECT 1
                FROM information_schema.tables
                WHERE table_schema = current_schema()
                  AND table_name = ?
                  AND table_type = 'BASE TABLE'
            )
            """;
        try (var ps = conn.prepareStatement(sql)) {
            ps.setString(1, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private static boolean currentSchemaHasBaseTables(Connection conn) throws SQLException {
        String sql = """
            SELECT EXISTS (
                SELECT 1
                FROM information_schema.tables
                WHERE table_schema = current_schema()
                  AND table_type = 'BASE TABLE'
            )
            """;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() && rs.getBoolean(1);
        }
    }

    private static void validateDatabaseFormatV2(Connection conn) throws SQLException {
        String sql = """
            SELECT database_format, database_generation
            FROM shine_database_metadata
            WHERE id = 1
            """;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                throw new SQLException(
                        "Invalid SHiNE PostgreSQL database: SHiNE_DB_V2 metadata row is missing.");
            }
            String format = rs.getString("database_format");
            int generation = rs.getInt("database_generation");
            if (!DB_FORMAT_MARKER.equals(format) || generation != DB_FORMAT_VERSION) {
                throw new SQLException(
                        "Unsupported SHiNE PostgreSQL database format: expected " + DB_FORMAT_MARKER
                                + " generation " + DB_FORMAT_VERSION
                                + ", found format=" + format + ", generation=" + generation);
            }
        }
    }

    private static int readCurrentSchemaVersion(Connection conn) throws SQLException {
        String sql = """
            SELECT schema_version
            FROM db_schema_version
            WHERE id = 1
            """;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                return SCHEMA_VERSION_1;
            }
            return rs.getInt(1);
        }
    }

    /**
     * blockchain_state — runtime-проекция: публичный blockchain key хранится
     * строго как Base64(32). Ранний импорт free-регистраций ошибочно сохранял
     * Base58, поэтому нормализация выполняется идемпотентно при старте.
     */
    private static void normalizeBlockchainStateKeysToBase64(Connection conn) throws SQLException {
        record StateKey(String login, int forkNumber, String key) {}
        List<StateKey> entries = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT login, fork_number, blockchain_key FROM blockchain_state_store")) {
            while (rs.next()) {
                entries.add(new StateKey(rs.getString("login"), rs.getInt("fork_number"), rs.getString("blockchain_key")));
            }
        }

        try (var update = conn.prepareStatement("""
                UPDATE blockchain_state_store
                SET blockchain_key = ?
                WHERE login = ? AND fork_number = ?
                """)) {
            for (StateKey entry : entries) {
                String normalized = KeyEncodingUtil.normalizeKeyToBase64_32(entry.key());
                if (normalized == null || normalized.equals(entry.key())) continue;
                update.setString(1, normalized);
                update.setString(2, entry.login());
                update.setInt(3, entry.forkNumber());
                update.addBatch();
            }
            update.executeBatch();
        }
    }

    private static void runSqlScript(Connection conn, String resourcePath) throws SQLException {
        String sqlScript = loadClasspathResource(resourcePath);
        List<String> statements = splitSqlStatements(sqlScript);

        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(true);
        try (Statement st = conn.createStatement()) {
            for (String statement : statements) {
                String trimmed = statement.trim();
                if (!trimmed.isEmpty()) {
                    st.execute(trimmed);
                }
            }
        } finally {
            conn.setAutoCommit(previousAutoCommit);
        }
    }

    private static String loadClasspathResource(String resourcePath) {
        try (InputStream in = DatabaseInitializer.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new RuntimeException("Resource not found: " + resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read resource: " + resourcePath, e);
        }
    }

    static List<String> splitSqlStatements(String sqlScript) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        String dollarQuoteTag = null;

        for (int i = 0; i < sqlScript.length(); i++) {
            char ch = sqlScript.charAt(i);

            if (inLineComment) {
                current.append(ch);
                if (ch == '\n') {
                    inLineComment = false;
                }
                continue;
            }

            if (inBlockComment) {
                current.append(ch);
                if (ch == '*' && i + 1 < sqlScript.length() && sqlScript.charAt(i + 1) == '/') {
                    current.append('/');
                    i += 1;
                    inBlockComment = false;
                }
                continue;
            }

            if (dollarQuoteTag != null) {
                if (startsWithAt(sqlScript, i, dollarQuoteTag)) {
                    current.append(dollarQuoteTag);
                    i += dollarQuoteTag.length() - 1;
                    dollarQuoteTag = null;
                } else {
                    current.append(ch);
                }
                continue;
            }

            if (inSingleQuote) {
                current.append(ch);
                if (ch == '\'') {
                    if (i + 1 < sqlScript.length() && sqlScript.charAt(i + 1) == '\'') {
                        current.append('\'');
                        i += 1;
                    } else {
                        inSingleQuote = false;
                    }
                }
                continue;
            }

            if (ch == '-' && i + 1 < sqlScript.length() && sqlScript.charAt(i + 1) == '-') {
                current.append("--");
                i += 1;
                inLineComment = true;
                continue;
            }

            if (ch == '/' && i + 1 < sqlScript.length() && sqlScript.charAt(i + 1) == '*') {
                current.append("/*");
                i += 1;
                inBlockComment = true;
                continue;
            }

            if (ch == '\'') {
                inSingleQuote = true;
                current.append(ch);
                continue;
            }

            String tag = readDollarQuoteTag(sqlScript, i);
            if (tag != null) {
                current.append(tag);
                i += tag.length() - 1;
                dollarQuoteTag = tag;
                continue;
            }

            if (ch == ';') {
                String statement = current.toString().trim();
                if (!statement.isEmpty()) {
                    statements.add(current.toString());
                }
                current.setLength(0);
                continue;
            }

            current.append(ch);
        }

        if (!current.isEmpty()) {
            String statement = current.toString().trim();
            if (!statement.isEmpty()) {
                statements.add(current.toString());
            }
        }
        return statements;
    }

    private static boolean startsWithAt(String sqlScript, int index, String token) {
        return sqlScript.regionMatches(index, token, 0, token.length());
    }

    private static String readDollarQuoteTag(String sqlScript, int index) {
        if (sqlScript.charAt(index) != '$') {
            return null;
        }

        int end = index + 1;
        while (end < sqlScript.length()) {
            char current = sqlScript.charAt(end);
            if (current == '$') {
                return sqlScript.substring(index, end + 1);
            }
            if (!(Character.isLetterOrDigit(current) || current == '_')) {
                return null;
            }
            end++;
        }
        return null;
    }
}
