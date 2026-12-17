package shine.db.dao;

import shine.db.DbController;
import shine.db.sql.CurrentUsersSql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * ConnectionsStateDAO — чтение текущего состояния связей из connections_state.
 *
 * ВАЖНО:
 * - login в запросах может быть в любом регистре;
 * - в ответах возвращаем логины в каноническом регистре через прямой lookup
 *   по актуальным PDA-данным и manual fallback.
 */
public final class ConnectionsStateDAO {

    private static volatile ConnectionsStateDAO instance;
    private final DbController db = DbController.getInstance();

    private ConnectionsStateDAO() {}

    public static ConnectionsStateDAO getInstance() {
        if (instance == null) {
            synchronized (ConnectionsStateDAO.class) {
                if (instance == null) instance = new ConnectionsStateDAO();
            }
        }
        return instance;
    }

    /**
     * Outgoing: список логинов (канонических), кому login поставил relType.
     */
    public List<String> listOutgoingByRelTypeCanonical(Connection c, String loginAnyCase, int relType) throws SQLException {
        String sql = """
            SELECT COALESCE(u_login.login, cs.to_login) AS friend_login
            FROM effective_connections_state cs
            LEFT JOIN %s
              ON LOWER(u_login.login) = LOWER(cs.to_login)
            WHERE LOWER(cs.login) = LOWER(?)
              AND cs.rel_type = ?
            ORDER BY friend_login
            """.formatted(CurrentUsersSql.usersSubquery("u_login"));

        List<String> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginAnyCase);
            ps.setInt(2, relType);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String v = rs.getString("friend_login");
                    if (v != null) out.add(v);
                }
            }
        }
        return out;
    }

    public boolean hasOutgoingByRelTypeCanonical(Connection c, String loginAnyCase, String peerLoginAnyCase, int relType) throws SQLException {
        String sql = """
            SELECT 1
            FROM effective_connections_state cs
            LEFT JOIN %s
              ON LOWER(u_login.login) = LOWER(cs.to_login)
            WHERE LOWER(cs.login) = LOWER(?)
              AND cs.rel_type = ?
              AND (
                    LOWER(cs.to_login) = LOWER(?)
                 OR LOWER(COALESCE(u_login.login, cs.to_login)) = LOWER(?)
              )
            LIMIT 1
            """.formatted(CurrentUsersSql.usersSubquery("u_login"));
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginAnyCase);
            ps.setInt(2, relType);
            ps.setString(3, peerLoginAnyCase);
            ps.setString(4, peerLoginAnyCase);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Incoming: список логинов (канонических), кто поставил relType пользователю login.
     */
    public List<String> listIncomingByRelTypeCanonical(Connection c, String loginAnyCase, int relType) throws SQLException {
        String sql = """
            SELECT COALESCE(u_actor.login, cs.login) AS friend_login
            FROM effective_connections_state cs
            LEFT JOIN %s ON LOWER(u_actor.login)=LOWER(cs.login)
            WHERE LOWER(cs.to_login)=LOWER(?) AND cs.rel_type=?
            ORDER BY friend_login
            """.formatted(CurrentUsersSql.usersSubquery("u_actor"));
        List<String> out=new ArrayList<>();
        try(PreparedStatement ps=c.prepareStatement(sql)){ ps.setString(1,loginAnyCase); ps.setInt(2,relType); try(ResultSet rs=ps.executeQuery()){while(rs.next()){String v=rs.getString("friend_login");if(v!=null)out.add(v);}}}
        return out;
    }

    /**
     * Mutual: список логинов (канонических), у кого дружба в обе стороны.
     */
    public List<String> listMutualByRelTypeCanonical(Connection c, String loginAnyCase, int relType) throws SQLException {
        String sql = """
            SELECT u.login AS friend_login
            FROM effective_connections_state a
            JOIN %s
              ON LOWER(u.login) = LOWER(a.to_login)
            WHERE LOWER(a.login) = LOWER(?)
              AND a.rel_type = ?
              AND EXISTS (
                SELECT 1
                FROM effective_connections_state b
                WHERE LOWER(b.login) = LOWER(a.to_login)
                  AND LOWER(b.to_login) = LOWER(a.login)
                  AND b.rel_type = a.rel_type
              )
            ORDER BY u.login
            """.formatted(CurrentUsersSql.usersSubquery("u"));

        List<String> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginAnyCase);
            ps.setInt(2, relType);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String v = rs.getString("friend_login");
                    if (v != null) out.add(v);
                }
            }
        }
        return out;
    }

    public void upsertRelation(Connection c,
                               String login,
                               int relType,
                               String toLogin,
                               String toBchName,
                               Integer toBlockNumber,
                               byte[] toBlockHash) throws SQLException {
        try (PreparedStatement deletePs = c.prepareStatement("""
            DELETE FROM connections_state
            WHERE LOWER(login) = LOWER(?)
              AND rel_type = ?
              AND LOWER(to_login) = LOWER(?)
            """)) {
            deletePs.setString(1, login);
            deletePs.setInt(2, relType);
            deletePs.setString(3, toLogin);
            deletePs.executeUpdate();
        }

        String sql = """
            INSERT INTO connections_state (login, rel_type, to_login, to_block_number, to_block_hash)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(login, rel_type, to_login, to_block_number, to_block_hash) DO NOTHING
            """;

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login.trim().toLowerCase(java.util.Locale.ROOT));
            ps.setInt(2, relType);
            ps.setString(3, toLogin.trim().toLowerCase(java.util.Locale.ROOT));
            if (toBlockNumber == null) ps.setNull(4, java.sql.Types.INTEGER); else ps.setInt(4, toBlockNumber);
            ps.setBytes(5, toBlockHash);
            ps.executeUpdate();
        }
    }

}
