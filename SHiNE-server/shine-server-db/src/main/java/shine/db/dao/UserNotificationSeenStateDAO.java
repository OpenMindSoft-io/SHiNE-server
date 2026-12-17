package shine.db.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public final class UserNotificationSeenStateDAO {
    private static final UserNotificationSeenStateDAO INSTANCE = new UserNotificationSeenStateDAO();
    private UserNotificationSeenStateDAO() {}
    public static UserNotificationSeenStateDAO getInstance() { return INSTANCE; }

    public long getSeenAt(Connection c, String login, String category) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("SELECT seen_at_ms FROM user_notification_seen_state WHERE owner_login=? AND category=?")) {
            ps.setString(1, login); ps.setString(2, category);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : 0L; }
        }
    }

    public long advance(Connection c, String login, String category, long seenAtMs, long signedAtMs, byte[] signedBlob) throws Exception {
        String sql = """
            INSERT INTO user_notification_seen_state(owner_login, category, seen_at_ms, signed_blob, signed_at_ms, updated_at_ms)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(owner_login, category) DO UPDATE SET
                seen_at_ms=EXCLUDED.seen_at_ms, signed_blob=EXCLUDED.signed_blob,
                signed_at_ms=EXCLUDED.signed_at_ms, updated_at_ms=EXCLUDED.updated_at_ms
            WHERE user_notification_seen_state.seen_at_ms < EXCLUDED.seen_at_ms
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login); ps.setString(2, category); ps.setLong(3, seenAtMs);
            ps.setBytes(4, signedBlob); ps.setLong(5, signedAtMs); ps.setLong(6, System.currentTimeMillis());
            ps.executeUpdate();
        }
        return getSeenAt(c, login, category);
    }
}
