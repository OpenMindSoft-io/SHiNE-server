package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.UserNotificationEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UserNotificationsStateDAO {
    private static volatile UserNotificationsStateDAO instance;
    private final DbController db = DbController.getInstance();

    private UserNotificationsStateDAO() {}

    public static UserNotificationsStateDAO getInstance() {
        if (instance == null) {
            synchronized (UserNotificationsStateDAO.class) {
                if (instance == null) instance = new UserNotificationsStateDAO();
            }
        }
        return instance;
    }

    public int upsert(Connection c, UserNotificationEntry e) throws SQLException {
        String sql = """
            INSERT INTO user_notifications_state (
                owner_login, notification_kind, created_at_ms, source_login, source_bch_name,
                source_block_number, source_block_hash, target_login, target_bch_name,
                target_block_number, target_block_hash, source_msg_sub_type, source_text
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(owner_login, notification_kind, source_bch_name, source_block_number, source_block_hash) DO UPDATE SET
                created_at_ms = EXCLUDED.created_at_ms,
                source_login = EXCLUDED.source_login,
                target_login = EXCLUDED.target_login,
                target_bch_name = EXCLUDED.target_bch_name,
                target_block_number = EXCLUDED.target_block_number,
                target_block_hash = EXCLUDED.target_block_hash,
                source_msg_sub_type = EXCLUDED.source_msg_sub_type,
                source_text = EXCLUDED.source_text
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, normalizedLogin(e.getOwnerLogin()));
            ps.setString(i++, e.getNotificationKind());
            ps.setLong(i++, e.getCreatedAtMs());
            ps.setString(i++, e.getSourceLogin());
            ps.setString(i++, e.getSourceBchName());
            ps.setInt(i++, e.getSourceBlockNumber());
            ps.setBytes(i++, e.getSourceBlockHash());
            if (e.getTargetLogin() != null) ps.setString(i++, e.getTargetLogin()); else ps.setNull(i++, Types.VARCHAR);
            if (e.getTargetBchName() != null) ps.setString(i++, e.getTargetBchName()); else ps.setNull(i++, Types.VARCHAR);
            if (e.getTargetBlockNumber() != null) ps.setInt(i++, e.getTargetBlockNumber()); else ps.setNull(i++, Types.INTEGER);
            if (e.getTargetBlockHash() != null) ps.setBytes(i++, e.getTargetBlockHash()); else ps.setNull(i++, Types.BINARY);
            ps.setInt(i++, e.getSourceMsgSubType());
            ps.setString(i++, e.getSourceText() == null ? "" : e.getSourceText());
            return ps.executeUpdate();
        }
    }

    public List<UserNotificationEntry> listByOwnerAndKind(Connection c, String ownerLogin, String kind, int limit) throws SQLException {
        String sql = """
            SELECT owner_login, notification_kind, created_at_ms, source_login, source_bch_name,
                   source_block_number, source_block_hash, target_login, target_bch_name,
                   target_block_number, target_block_hash, source_msg_sub_type, source_text
            FROM user_notifications_state
            WHERE owner_login = ? AND notification_kind = ?
            ORDER BY created_at_ms DESC, source_block_number DESC
            LIMIT ?
            """;
        List<UserNotificationEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, normalizedLogin(ownerLogin));
            ps.setString(2, kind);
            ps.setInt(3, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapRow(rs));
            }
        }
        return out;
    }

    public List<UserNotificationEntry> listVisible(Connection c, String ownerLogin, String kind, long seenAtMs, long cutoffMs) throws SQLException {
        String sql = """
            SELECT owner_login, notification_kind, created_at_ms, source_login, source_bch_name,
                   source_block_number, source_block_hash, target_login, target_bch_name,
                   target_block_number, target_block_hash, source_msg_sub_type, source_text
            FROM user_notifications_state
            WHERE owner_login = ? AND notification_kind = ?
              AND (created_at_ms > ? OR created_at_ms >= ?)
            ORDER BY created_at_ms DESC, source_block_number DESC
            """;
        List<UserNotificationEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, normalizedLogin(ownerLogin)); ps.setString(2, kind); ps.setLong(3, Math.max(0, seenAtMs));
            ps.setLong(4, Math.max(0, cutoffMs));
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(mapRow(rs)); }
        }
        return out;
    }

    public long countUnseen(Connection c, String ownerLogin, String kind, long seenAtMs) throws SQLException {
        String sql = "SELECT COUNT(*) FROM user_notifications_state WHERE owner_login = ? AND notification_kind = ? AND created_at_ms > ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, normalizedLogin(ownerLogin)); ps.setString(2, kind); ps.setLong(3, Math.max(0, seenAtMs));
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : 0L; }
        }
    }

    private static UserNotificationEntry mapRow(ResultSet rs) throws SQLException {
        UserNotificationEntry e = new UserNotificationEntry();
        e.setOwnerLogin(rs.getString("owner_login"));
        e.setNotificationKind(rs.getString("notification_kind"));
        e.setCreatedAtMs(rs.getLong("created_at_ms"));
        e.setSourceLogin(rs.getString("source_login"));
        e.setSourceBchName(rs.getString("source_bch_name"));
        e.setSourceBlockNumber(rs.getInt("source_block_number"));
        e.setSourceBlockHash(rs.getBytes("source_block_hash"));
        e.setTargetLogin(rs.getString("target_login"));
        e.setTargetBchName(rs.getString("target_bch_name"));
        Object targetBlockNumber = rs.getObject("target_block_number");
        e.setTargetBlockNumber(targetBlockNumber == null ? null : ((Number) targetBlockNumber).intValue());
        e.setTargetBlockHash(rs.getBytes("target_block_hash"));
        e.setSourceMsgSubType(rs.getInt("source_msg_sub_type"));
        e.setSourceText(rs.getString("source_text"));
        return e;
    }

    /**
     * owner_login — технический FK на normalized_login. Исходный регистр остаётся
     * в полях подписанного блока и в отображаемых source/target login.
     */
    private static String normalizedLogin(String login) {
        return login == null ? null : login.trim().toLowerCase(Locale.ROOT);
    }
}
