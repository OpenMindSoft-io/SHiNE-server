package shine.db.dao;

import shine.db.DbController;
import shine.db.KeyEncodingUtil;
import shine.db.entities.CurrentUserEntry;
import shine.db.sql.CurrentUsersSql;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * CurrentUsersDAO — совместимый runtime-доступ к текущему срезу пользователей.
 *
 * Источник:
 *  - solana_user_pda_current
 *
 * Колонки:
 *  - login           TEXT PRIMARY KEY
 *  - blockchain_name TEXT NOT NULL
 *  - solana_key      TEXT NOT NULL
 *  - blockchain_key  TEXT NOT NULL
 *  - client_key      TEXT NOT NULL
 *
 * Правило работы с соединениями:
 *  - методы с Connection НЕ закрывают соединение
 *  - методы без Connection сами открывают и закрывают соединение
 */
public final class CurrentUsersDAO {

    private static volatile CurrentUsersDAO instance;
    private final DbController db = DbController.getInstance();

    private CurrentUsersDAO() {}

    public static CurrentUsersDAO getInstance() {
        if (instance == null) {
            synchronized (CurrentUsersDAO.class) {
                if (instance == null) instance = new CurrentUsersDAO();
            }
        }
        return instance;
    }

    // -------------------- EXISTS --------------------

    /** Проверка существования по login (case-insensitive) с внешним соединением. Соединение НЕ закрывает. */
    public boolean existsByLogin(Connection c, String login) throws SQLException {
        String sql = """
            SELECT 1
            FROM %s
            WHERE normalized_login = LOWER(BTRIM(?))
            LIMIT 1
            """.formatted(CurrentUsersSql.usersSubquery("su"));

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Проверка существования по login (case-insensitive) без внешнего соединения. Сам открывает/закрывает. */
    public boolean existsByLogin(String login) throws SQLException {
        try (Connection c = db.getConnection()) {
            return existsByLogin(c, login);
        }
    }

    /** Проверка существования по blockchain_name (case-sensitive, как в БД) с внешним соединением. */
    public boolean existsByBlockchainName(Connection c, String blockchainName) throws SQLException {
        String sql = """
            SELECT 1
            FROM %s
            WHERE blockchain_name = ?
            LIMIT 1
            """.formatted(CurrentUsersSql.usersSubquery("su"));

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, blockchainName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Проверка существования по blockchain_name без внешнего соединения. */
    public boolean existsByBlockchainName(String blockchainName) throws SQLException {
        try (Connection c = db.getConnection()) {
            return existsByBlockchainName(c, blockchainName);
        }
    }

    // -------------------- SELECT --------------------

    /** Получить по login (case-insensitive) с внешним соединением. Соединение НЕ закрывает. */
    public CurrentUserEntry getByLogin(Connection c, String login) throws SQLException {
        String sql = """
            SELECT
                login,
                blockchain_name,
                solana_key,
                blockchain_key,
                client_key
            FROM %s
            WHERE normalized_login = LOWER(BTRIM(?))
            """.formatted(CurrentUsersSql.usersSubquery("su"));

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return mapRow(rs);
            }
        }
    }

    /** Получить по login (case-insensitive) без внешнего соединения. Сам открывает/закрывает. */
    public CurrentUserEntry getByLogin(String login) throws SQLException {
        try (Connection c = db.getConnection()) {
            return getByLogin(c, login);
        }
    }

    /** Получить по blockchain_name (case-sensitive) с внешним соединением. Соединение НЕ закрывает. */
    public CurrentUserEntry getByBlockchainName(Connection c, String blockchainName) throws SQLException {
        String sql = """
            SELECT
                login,
                blockchain_name,
                solana_key,
                blockchain_key,
                client_key
            FROM %s
            WHERE blockchain_name = ?
            """.formatted(CurrentUsersSql.usersSubquery("su"));

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, blockchainName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return mapRow(rs);
            }
        }
    }

    /** Получить по blockchain_name без внешнего соединения. */
    public CurrentUserEntry getByBlockchainName(String blockchainName) throws SQLException {
        try (Connection c = db.getConnection()) {
            return getByBlockchainName(c, blockchainName);
        }
    }

    /** Поиск по префиксу с внешним соединением. Соединение НЕ закрывает. */
    public List<CurrentUserEntry> searchByLoginPrefix(Connection c, String prefix) throws SQLException {
        return searchByLoginPrefix(c, prefix, null);
    }

    /** Поиск по префиксу с optional-фильтром server PDA. Соединение НЕ закрывает. */
    public List<CurrentUserEntry> searchByLoginPrefix(Connection c, String prefix, Boolean isServer) throws SQLException {
        String sql = """
            SELECT
                login,
                blockchain_name,
                solana_key,
                blockchain_key,
                client_key
            FROM %s
            WHERE normalized_login LIKE LOWER(BTRIM(?))
              AND (? IS NULL OR is_server = ?)
            ORDER BY login
            LIMIT 5
            """.formatted(CurrentUsersSql.usersSubquery("su"));

        List<CurrentUserEntry> result = new ArrayList<>();

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, prefix.trim() + "%");
            if (isServer == null) {
                ps.setNull(2, Types.BOOLEAN);
                ps.setNull(3, Types.BOOLEAN);
            } else {
                ps.setBoolean(2, isServer);
                ps.setBoolean(3, isServer);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(mapRow(rs));
            }
        }

        return result;
    }

    /** Поиск по префиксу без внешнего соединения. Сам открывает/закрывает. */
    public List<CurrentUserEntry> searchByLoginPrefix(String prefix) throws SQLException {
        return searchByLoginPrefix(prefix, null);
    }

    /** Поиск по префиксу без внешнего соединения с optional-фильтром server PDA. */
    public List<CurrentUserEntry> searchByLoginPrefix(String prefix, Boolean isServer) throws SQLException {
        try (Connection c = db.getConnection()) {
            return searchByLoginPrefix(c, prefix, isServer);
        }
    }

    /** Поиск логинов и публичных имён; результат не раскрывает приватные ключи PDA. */
    public record SearchUserCard(String login, String displayName, String avatarAr, String accountRole) {}

    public List<SearchUserCard> searchDirectory(String query, Boolean isServer, int limit) throws SQLException {
        String term = query.trim().toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceFirst("^@+", "").strip();
        if (term.isBlank()) return List.of();
        String login = "replace(lower(su.login), 'ё', 'е')";
        String local = "split_part(" + login + ", '@', 1)";
        String namespace = "split_part(" + login + ", '@', 2)";
        String name = "replace(lower(coalesce(up.first_name, '') || ' ' || coalesce(up.last_name, '')), 'ё', 'е')";
        List<String> conditions = new ArrayList<>();
        List<String> params = new ArrayList<>();
        for (String token : term.split("(?U)\\s+")) {
            if (token.contains("@")) {
                String[] parts = token.split("@", -1);
                if (parts.length != 2 || parts[0].isEmpty()) return List.of();
                conditions.add("(" + local + " LIKE ? ESCAPE '!' AND " + namespace + " LIKE ? ESCAPE '!')");
                params.add("%" + escapeDirectoryLike(parts[0]) + "%");
                params.add(escapeDirectoryLike(parts[1]) + "%");
            } else {
                conditions.add("(" + local + " LIKE ? ESCAPE '!' OR " + name + " LIKE ? ESCAPE '!')");
                String pattern = "%" + escapeDirectoryLike(token) + "%";
                params.add(pattern);
                params.add(pattern);
            }
        }
        String rankTerm = term.split("@", -1)[0];
        String sql = """
            SELECT su.login, coalesce(up.first_name, '') AS first_name,
                   coalesce(up.last_name, '') AS last_name, coalesce(up.ava_ar, '') AS ava_ar, up.account_role
            FROM user_identity_current su
            LEFT JOIN user_profile_state up ON lower(up.login) = lower(su.login)
            WHERE (? IS NULL OR su.is_server = ?) AND %s
            ORDER BY CASE WHEN %s = ? THEN 0 WHEN %s = ? THEN 1
                          WHEN %s LIKE ? ESCAPE '!' THEN 2
                          WHEN %s LIKE ? ESCAPE '!' THEN 3 ELSE 4 END,
                     lower(su.login)
            LIMIT ?
            """.formatted(String.join(" AND ", conditions), login, local, local, name);
        List<SearchUserCard> users = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            if (isServer == null) { ps.setNull(i++, Types.BOOLEAN); ps.setNull(i++, Types.BOOLEAN); }
            else { ps.setBoolean(i++, isServer); ps.setBoolean(i++, isServer); }
            for (String param : params) ps.setString(i++, param);
            ps.setString(i++, term);
            ps.setString(i++, rankTerm);
            ps.setString(i++, escapeDirectoryLike(rankTerm) + "%");
            ps.setString(i++, escapeDirectoryLike(term) + "%");
            ps.setInt(i, Math.min(50, Math.max(1, limit)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String publicName = (rs.getString("first_name") + " " + rs.getString("last_name")).trim();
                    users.add(new SearchUserCard(rs.getString("login"), publicName, rs.getString("ava_ar"), rs.getString("account_role")));
                }
            }
        }
        return users;
    }

    private static String escapeDirectoryLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    // -------------------- MAPPER --------------------

    private CurrentUserEntry mapRow(ResultSet rs) throws SQLException {
        CurrentUserEntry e = new CurrentUserEntry();

        e.setLogin(rs.getString("login"));
        e.setBlockchainName(rs.getString("blockchain_name"));
        // user_identity_current хранит публичные ключи в Base58. Некоторые
        // 43-символьные значения также выглядят как Base64(32), поэтому
        // автоматическое определение формата здесь неоднозначно.
        e.setSolanaKey(KeyEncodingUtil.base58KeyToBase64_32(rs.getString("solana_key")));
        e.setBlockchainKey(KeyEncodingUtil.base58KeyToBase64_32(rs.getString("blockchain_key")));
        e.setClientKey(KeyEncodingUtil.base58KeyToBase64_32(rs.getString("client_key")));

        return e;
    }
}
