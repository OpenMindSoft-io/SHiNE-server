package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.DmSyncPeerStateEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class DmSyncPeerStateDAO {
    private static volatile DmSyncPeerStateDAO instance;
    private final DbController db = DbController.getInstance();

    private DmSyncPeerStateDAO() {}

    public static DmSyncPeerStateDAO getInstance() {
        if (instance == null) {
            synchronized (DmSyncPeerStateDAO.class) {
                if (instance == null) instance = new DmSyncPeerStateDAO();
            }
        }
        return instance;
    }

    public DmSyncPeerStateEntry getOrCreate(String ownerLogin, String remoteServerLogin, String remoteServerUrl) throws SQLException {
        DmSyncPeerStateEntry existing = get(ownerLogin, remoteServerLogin);
        if (existing != null) {
            if (remoteServerUrl != null && !remoteServerUrl.isBlank()
                    && !remoteServerUrl.equals(existing.getRemoteServerUrl())) {
                touchRemoteUrl(ownerLogin, remoteServerLogin, remoteServerUrl);
                existing.setRemoteServerUrl(remoteServerUrl);
            }
            return existing;
        }

        long nowMs = System.currentTimeMillis();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                INSERT INTO dm_sync_peer_state (
                    owner_login, remote_server_login, remote_server_url,
                    cursor_stored_at_ms, cursor_message_key, bootstrap_completed,
                    last_sync_at_ms, last_error, updated_at_ms
                ) VALUES (?, ?, ?, 0, '', FALSE, NULL, NULL, ?)
                ON CONFLICT DO NOTHING
                """)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            ps.setString(3, remoteServerUrl == null ? "" : remoteServerUrl);
            ps.setLong(4, nowMs);
            ps.executeUpdate();
        }
        existing = get(ownerLogin, remoteServerLogin);
        if (existing == null) {
            throw new SQLException("Failed to create dm_sync_peer_state row");
        }
        return existing;
    }

    public void updateSuccess(
            String ownerLogin,
            String remoteServerLogin,
            String remoteServerUrl,
            long cursorStoredAtMs,
            String cursorMessageKey,
            boolean bootstrapCompleted
    ) throws SQLException {
        long nowMs = System.currentTimeMillis();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                INSERT INTO dm_sync_peer_state (
                    owner_login, remote_server_login, remote_server_url,
                    cursor_stored_at_ms, cursor_message_key, bootstrap_completed,
                    last_sync_at_ms, last_error, updated_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?)
                ON CONFLICT (owner_login, remote_server_login) DO UPDATE SET
                    remote_server_url = EXCLUDED.remote_server_url,
                    cursor_stored_at_ms = EXCLUDED.cursor_stored_at_ms,
                    cursor_message_key = EXCLUDED.cursor_message_key,
                    bootstrap_completed = EXCLUDED.bootstrap_completed,
                    last_sync_at_ms = EXCLUDED.last_sync_at_ms,
                    last_error = NULL,
                    updated_at_ms = EXCLUDED.updated_at_ms
                """)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            ps.setString(3, remoteServerUrl == null ? "" : remoteServerUrl);
            ps.setLong(4, Math.max(0L, cursorStoredAtMs));
            ps.setString(5, cursorMessageKey == null ? "" : cursorMessageKey);
            ps.setBoolean(6, bootstrapCompleted);
            ps.setLong(7, nowMs);
            ps.setLong(8, nowMs);
            ps.executeUpdate();
        }
    }

    public void updateError(String ownerLogin, String remoteServerLogin, String remoteServerUrl, String error) throws SQLException {
        long nowMs = System.currentTimeMillis();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                INSERT INTO dm_sync_peer_state (
                    owner_login, remote_server_login, remote_server_url,
                    cursor_stored_at_ms, cursor_message_key, bootstrap_completed,
                    last_sync_at_ms, last_error, updated_at_ms
                ) VALUES (?, ?, ?, 0, '', FALSE, NULL, ?, ?)
                ON CONFLICT (owner_login, remote_server_login) DO UPDATE SET
                    remote_server_url = EXCLUDED.remote_server_url,
                    last_error = EXCLUDED.last_error,
                    updated_at_ms = EXCLUDED.updated_at_ms
                """)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            ps.setString(3, remoteServerUrl == null ? "" : remoteServerUrl);
            ps.setString(4, truncate(error));
            ps.setLong(5, nowMs);
            ps.executeUpdate();
        }
    }

    private DmSyncPeerStateEntry get(String ownerLogin, String remoteServerLogin) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                SELECT owner_login, remote_server_login, remote_server_url,
                       cursor_stored_at_ms, cursor_message_key, bootstrap_completed,
                       last_sync_at_ms, last_error, updated_at_ms
                FROM dm_sync_peer_state
                WHERE LOWER(owner_login) = LOWER(?)
                  AND LOWER(remote_server_login) = LOWER(?)
                LIMIT 1
                """)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, remoteServerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                DmSyncPeerStateEntry e = new DmSyncPeerStateEntry();
                e.setOwnerLogin(rs.getString("owner_login"));
                e.setRemoteServerLogin(rs.getString("remote_server_login"));
                e.setRemoteServerUrl(rs.getString("remote_server_url"));
                e.setCursorStoredAtMs(rs.getLong("cursor_stored_at_ms"));
                e.setCursorMessageKey(rs.getString("cursor_message_key"));
                e.setBootstrapCompleted(rs.getBoolean("bootstrap_completed"));
                long lastSyncAt = rs.getLong("last_sync_at_ms");
                e.setLastSyncAtMs(rs.wasNull() ? null : lastSyncAt);
                e.setLastError(rs.getString("last_error"));
                e.setUpdatedAtMs(rs.getLong("updated_at_ms"));
                return e;
            }
        }
    }

    private void touchRemoteUrl(String ownerLogin, String remoteServerLogin, String remoteServerUrl) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                UPDATE dm_sync_peer_state
                SET remote_server_url = ?, updated_at_ms = ?
                WHERE LOWER(owner_login) = LOWER(?)
                  AND LOWER(remote_server_login) = LOWER(?)
                """)) {
            ps.setString(1, remoteServerUrl);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, ownerLogin);
            ps.setString(4, remoteServerLogin);
            ps.executeUpdate();
        }
    }

    private static String truncate(String value) {
        if (value == null) return null;
        String clean = value.trim();
        if (clean.length() <= 500) return clean;
        return clean.substring(0, 500);
    }
}
