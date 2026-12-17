package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.UserParamEntry;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * UserParamsDAO — хранение сохранённых параметров пользователя.
 *
 * Правило:
 * - методы с Connection НЕ закрывают соединение
 * - методы без Connection сами открывают и закрывают соединение
 *
 * ЛОГИКА time_ms:
 * - БД принимает запись только если она "новее" (time_ms строго больше текущего).
 * - Реализовано атомарно одним SQL: UPSERT + WHERE users_params.time_ms < excluded.time_ms
 */
public final class UserParamsDAO {

    private static volatile UserParamsDAO instance;
    private final DbController db = DbController.getInstance();

    private UserParamsDAO() { }

    public static UserParamsDAO getInstance() {
        if (instance == null) {
            synchronized (UserParamsDAO.class) {
                if (instance == null) instance = new UserParamsDAO();
            }
        }
        return instance;
    }

    // -------------------- UPSERT (IF NEWER) --------------------

    public int upsertIfNewer(Connection c, UserParamEntry e) throws SQLException {
        if ("gender".equalsIgnoreCase(e.getParam())) return 0;
        if ("account_role".equalsIgnoreCase(e.getParam()) && hasDeclaredIdentity(c, e.getLogin())) return 0;
        String sql = """
            INSERT INTO users_params (
                login,
                param,
                time_ms,
                value,
                client_key,
                signature
            ) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(login, param)
            DO UPDATE SET
                time_ms    = excluded.time_ms,
                value      = excluded.value,
                client_key = excluded.client_key,
                signature  = excluded.signature
            WHERE users_params.time_ms < excluded.time_ms
            """;

        int changed;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, e.getLogin());
            ps.setString(2, e.getParam());
            ps.setLong(3, e.getTimeMs());
            ps.setString(4, e.getValue());

            if (e.getClientKey() != null) ps.setString(5, e.getClientKey());
            else ps.setNull(5, Types.VARCHAR);

            if (e.getSignature() != null) ps.setString(6, e.getSignature());
            else ps.setNull(6, Types.VARCHAR);

            changed = ps.executeUpdate();
        }
        if (changed > 0 && affectsFastProfile(e.getParam())) {
            refreshFastProfileAndDerivedState(c, e.getLogin(), e.getParam());
        }
        return changed;
    }

    public int upsertIfNewer(UserParamEntry e) throws SQLException {
        try (Connection c = db.getConnection()) {
            return upsertIfNewer(c, e);
        }
    }


    private static boolean affectsFastProfile(String param) {
        if (param == null) return false;
        return switch (param) {
            case "first_name", "last_name", "ava", "account_role", "shine" -> true;
            default -> false;
        };
    }

    private static void refreshFastProfileAndDerivedState(Connection c, String login, String param) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT shine_refresh_user_profile(?)")) {
            ps.setString(1, login);
            ps.execute();
        }
        if ("account_role".equals(param) || "shine".equals(param)) {
            try (PreparedStatement ps = c.prepareStatement("SELECT shine_refresh_related_user_stats(?)")) {
                ps.setString(1, login);
                ps.execute();
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT shine_refresh_message_qualified_likes_for_actor(?)")) {
                ps.setString(1, login);
                ps.execute();
            }
        }
    }

    public static boolean hasDeclaredIdentity(Connection c, String login) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM account_identity_state WHERE login=LOWER(?)")) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    // -------------------- SELECT --------------------

    public UserParamEntry getByLoginAndParam(Connection c, String login, String param) throws SQLException {
        if ("gender".equalsIgnoreCase(param)) return null;
        String sql = """
            SELECT
                login,
                param,
                time_ms,
                value,
                client_key,
                signature
            FROM users_params
            WHERE LOWER(login) = LOWER(?) AND param = ?
            LIMIT 1
            """;

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            ps.setString(2, param);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return mapRow(rs);
            }
        }
    }

    public UserParamEntry getByLoginAndParam(String login, String param) throws SQLException {
        try (Connection c = db.getConnection()) {
            return getByLoginAndParam(c, login, param);
        }
    }

    public List<UserParamEntry> getByLogin(Connection c, String login) throws SQLException {
        String sql = """
            SELECT
                login,
                param,
                time_ms,
                value,
                client_key,
                signature
            FROM users_params
            WHERE LOWER(login) = LOWER(?) AND LOWER(param) <> 'gender'
            ORDER BY time_ms DESC
            """;

        List<UserParamEntry> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapRow(rs));
            }
        }
        return list;
    }

    public List<UserParamEntry> getByLogin(String login) throws SQLException {
        try (Connection c = db.getConnection()) {
            return getByLogin(c, login);
        }
    }

    // -------------------- MAPPER --------------------

    private static UserParamEntry mapRow(ResultSet rs) throws SQLException {
        UserParamEntry e = new UserParamEntry();
        e.setLogin(rs.getString("login"));
        e.setParam(rs.getString("param"));
        e.setTimeMs(rs.getLong("time_ms"));
        e.setValue(rs.getString("value"));

        String dk = rs.getString("client_key");
        if (rs.wasNull()) dk = null;
        e.setClientKey(dk);

        String sig = rs.getString("signature");
        if (rs.wasNull()) sig = null;
        e.setSignature(sig);

        return e;
    }
}
