package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.UserSettingsSyncPeerStateEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class UserSettingsSyncPeerStateDAO {

    private static volatile UserSettingsSyncPeerStateDAO instance;
    private final DbController db = DbController.getInstance();

    private UserSettingsSyncPeerStateDAO() {}

    public static UserSettingsSyncPeerStateDAO getInstance() {
        if (instance == null) {
            synchronized (UserSettingsSyncPeerStateDAO.class) {
                if (instance == null) instance = new UserSettingsSyncPeerStateDAO();
            }
        }
        return instance;
    }

    public UserSettingsSyncPeerStateEntry getOrCreate(Connection c, String ownerLogin, String remoteServerLogin, String remoteServerUrl) throws SQLException {
        UserSettingsSyncPeerStateEntry existing = get(c, ownerLogin, remoteServerLogin);
        if (existing != null) return existing;
        long nowMs = System.currentTimeMillis();
        String sql = """
            INSERT INTO user_settings_sync_peer_state (
                owner_login, remote_server_login, remote_server_url,
                cursor_time_ms, cursor_setting_key, bootstrap_completed,
                last_sync_at_ms, last_error, updated_at_ms
            ) VALUES (?, ?, ?, 0, '', FALSE, NULL, NULL, ?)
            ON CONFLICT (owner_login, remote_server_login) DO UPDATE SET
                remote_server_url = EXCLUDED.remote_server_url,
                updated_at_ms = EXCLUDED.updated_at_ms
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            ps.setString(3, remoteServerUrl);
            ps.setLong(4, nowMs);
            ps.executeUpdate();
        }
        return get(c, ownerLogin, remoteServerLogin);
    }

    public UserSettingsSyncPeerStateEntry get(Connection c, String ownerLogin, String remoteServerLogin) throws SQLException {
        String sql = """
            SELECT owner_login, remote_server_login, remote_server_url, cursor_time_ms, cursor_setting_key,
                   bootstrap_completed, last_sync_at_ms, last_error, updated_at_ms
            FROM user_settings_sync_peer_state
            WHERE LOWER(owner_login) = LOWER(?) AND LOWER(remote_server_login) = LOWER(?)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public int updateSuccess(String ownerLogin, String remoteServerLogin, String remoteServerUrl, long cursorTimeMs, String cursorSettingKey, boolean bootstrapCompleted) throws SQLException {
        try (Connection c = db.getConnection()) {
            String sql = """
                INSERT INTO user_settings_sync_peer_state (
                    owner_login, remote_server_login, remote_server_url,
                    cursor_time_ms, cursor_setting_key, bootstrap_completed,
                    last_sync_at_ms, last_error, updated_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?)
                ON CONFLICT (owner_login, remote_server_login) DO UPDATE SET
                    remote_server_url = EXCLUDED.remote_server_url,
                    cursor_time_ms = EXCLUDED.cursor_time_ms,
                    cursor_setting_key = EXCLUDED.cursor_setting_key,
                    bootstrap_completed = EXCLUDED.bootstrap_completed,
                    last_sync_at_ms = EXCLUDED.last_sync_at_ms,
                    last_error = NULL,
                    updated_at_ms = EXCLUDED.updated_at_ms
                """;
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                long nowMs = System.currentTimeMillis();
                ps.setString(1, ownerLogin);
                ps.setString(2, remoteServerLogin);
                ps.setString(3, remoteServerUrl);
                ps.setLong(4, Math.max(0L, cursorTimeMs));
                ps.setString(5, cursorSettingKey == null ? "" : cursorSettingKey);
                ps.setBoolean(6, bootstrapCompleted);
                ps.setLong(7, nowMs);
                ps.setLong(8, nowMs);
                return ps.executeUpdate();
            }
        }
    }

    public int updateError(String ownerLogin, String remoteServerLogin, String remoteServerUrl, String error) throws SQLException {
        try (Connection c = db.getConnection()) {
            String sql = """
                INSERT INTO user_settings_sync_peer_state (
                    owner_login, remote_server_login, remote_server_url,
                    cursor_time_ms, cursor_setting_key, bootstrap_completed,
                    last_sync_at_ms, last_error, updated_at_ms
                ) VALUES (?, ?, ?, 0, '', FALSE, NULL, ?, ?)
                ON CONFLICT (owner_login, remote_server_login) DO UPDATE SET
                    remote_server_url = EXCLUDED.remote_server_url,
                    last_error = EXCLUDED.last_error,
                    updated_at_ms = EXCLUDED.updated_at_ms
                """;
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                long nowMs = System.currentTimeMillis();
                ps.setString(1, ownerLogin);
                ps.setString(2, remoteServerLogin);
                ps.setString(3, remoteServerUrl);
                ps.setString(4, error);
                ps.setLong(5, nowMs);
                return ps.executeUpdate();
            }
        }
    }

    public int clearBootstrap(String ownerLogin, String remoteServerLogin, String remoteServerUrl) throws SQLException {
        return updateSuccess(ownerLogin, remoteServerLogin, remoteServerUrl, 0L, "", false);
    }

    public int deleteAllForOwner(String ownerLogin) throws SQLException {
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM user_settings_sync_peer_state WHERE LOWER(owner_login) = LOWER(?)")) {
                ps.setString(1, ownerLogin);
                return ps.executeUpdate();
            }
        }
    }

    private static UserSettingsSyncPeerStateEntry mapRow(ResultSet rs) throws SQLException {
        UserSettingsSyncPeerStateEntry e = new UserSettingsSyncPeerStateEntry();
        e.setOwnerLogin(rs.getString("owner_login"));
        e.setRemoteServerLogin(rs.getString("remote_server_login"));
        e.setRemoteServerUrl(rs.getString("remote_server_url"));
        e.setCursorTimeMs(rs.getLong("cursor_time_ms"));
        e.setCursorSettingKey(rs.getString("cursor_setting_key"));
        e.setBootstrapCompleted(rs.getBoolean("bootstrap_completed"));
        long lastSyncAtMs = rs.getLong("last_sync_at_ms");
        e.setLastSyncAtMs(rs.wasNull() ? null : lastSyncAtMs);
        e.setLastError(rs.getString("last_error"));
        e.setUpdatedAtMs(rs.getLong("updated_at_ms"));
        return e;
    }
}
