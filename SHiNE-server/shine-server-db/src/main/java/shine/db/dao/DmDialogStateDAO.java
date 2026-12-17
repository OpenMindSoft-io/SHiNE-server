package shine.db.dao;

import shine.db.DbController;
import shine.db.MsgSubType;
import shine.db.entities.SignedMessageEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DmDialogStateDAO {
    private static volatile DmDialogStateDAO instance;
    private final DbController db = DbController.getInstance();

    private DmDialogStateDAO() {}

    public static DmDialogStateDAO getInstance() {
        if (instance == null) {
            synchronized (DmDialogStateDAO.class) {
                if (instance == null) instance = new DmDialogStateDAO();
            }
        }
        return instance;
    }

    public void bootstrapIfEmpty(Connection c) throws SQLException {
        if (c == null) return;
        if (hasAnyRow(c)) return;

        boolean prevAutoCommit = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            for (PairItem pair : listConversationPairs(c)) {
                refreshConversationPair(c, pair.ownerLogin(), pair.peerLogin());
            }
            c.commit();
        } catch (Exception e) {
            try { c.rollback(); } catch (Exception ignored) {}
            if (e instanceof SQLException sqlEx) throw sqlEx;
            throw new SQLException("Failed to bootstrap dm_dialog_state", e);
        } finally {
            c.setAutoCommit(prevAutoCommit);
        }
    }

    public void refreshConversationPair(Connection c, String ownerLogin, String peerLogin) throws SQLException {
        String cleanOwner = normalize(ownerLogin);
        String cleanPeer = normalize(peerLogin);
        if (cleanOwner.isEmpty() || cleanPeer.isEmpty()) return;
        if (cleanOwner.equalsIgnoreCase(cleanPeer)) return;
        refreshConversation(c, cleanOwner, cleanPeer);
        refreshConversation(c, cleanPeer, cleanOwner);
    }

    public List<DialogSummary> listInboxDialogs(Connection c, String ownerLogin) throws SQLException {
        String cleanOwner = normalize(ownerLogin);
        if (cleanOwner.isEmpty()) return List.of();

        Map<String, DialogSummary> byPeer = new LinkedHashMap<>();
        List<String> contacts = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, cleanOwner, MsgSubType.CONNECTION_CONTACT);
        List<String> friends = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, cleanOwner, MsgSubType.CONNECTION_FRIEND);
        List<String> closeFriends = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, cleanOwner, MsgSubType.CONNECTION_CLOSE_FRIEND);

        try (PreparedStatement ps = c.prepareStatement("""
            SELECT owner_login, peer_login, relation_flag, last_message_blob_b64,
                   last_message_time_ms, unread_count, last_read_receipt_time_ms,
                   updated_at_ms
            FROM dm_dialog_state
            WHERE LOWER(owner_login) = LOWER(?)
            """)) {
            ps.setString(1, cleanOwner);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long lastMessageTimeMs = rs.getLong("last_message_time_ms");
                    int unreadCount = rs.getInt("unread_count");
                    DialogSummary row = new DialogSummary(
                            rs.getString("owner_login"),
                            rs.getString("peer_login"),
                            normalizeRelationFlag(rs.getString("relation_flag")),
                            rs.getString("last_message_blob_b64"),
                            lastMessageTimeMs,
                            unreadCount,
                            rs.getLong("last_read_receipt_time_ms"),
                            rs.getLong("updated_at_ms"),
                            lastMessageTimeMs > 0 || unreadCount > 0
                    );
                    byPeer.put(normKey(row.peerLogin()), row);
                }
            }
        }

        for (String peer : contacts) {
            addOrUpdateSummary(byPeer, cleanOwner, peer, "contact", false);
        }
        for (String peer : friends) {
            addOrUpdateSummary(byPeer, cleanOwner, peer, "friend", false);
        }
        for (String peer : closeFriends) {
            addOrUpdateSummary(byPeer, cleanOwner, peer, "close_friend", false);
        }

        for (DialogSummary row : new ArrayList<>(byPeer.values())) {
            String relationFlag = resolveRelationFlag(c, cleanOwner, row.peerLogin());
            byPeer.put(normKey(row.peerLogin()), new DialogSummary(
                    row.ownerLogin(),
                    row.peerLogin(),
                    relationFlag,
                    row.lastMessageBlobB64(),
                    row.lastMessageTimeMs(),
                    row.unreadCount(),
                    row.lastReadReceiptTimeMs(),
                    row.updatedAtMs(),
                    row.hasDialog()
            ));
        }

        List<DialogSummary> out = new ArrayList<>(byPeer.values());
        out.sort((a, b) -> {
            int cmp = Long.compare(b.lastMessageTimeMs(), a.lastMessageTimeMs());
            if (cmp != 0) return cmp;
            return normalize(a.peerLogin()).compareToIgnoreCase(normalize(b.peerLogin()));
        });
        return out;
    }

    /** Снимок счётчика после записи DM. Используется только сервером для push/WS, не отдаёт текст сообщения. */
    public NotificationState getNotificationState(String ownerLogin, String peerLogin) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 SELECT unread_count, updated_at_ms
                 FROM dm_dialog_state
                 WHERE LOWER(owner_login) = LOWER(?) AND LOWER(peer_login) = LOWER(?)
                 LIMIT 1
                 """)) {
            ps.setString(1, normalize(ownerLogin));
            ps.setString(2, normalize(peerLogin));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new NotificationState(Math.max(0, rs.getInt("unread_count")), rs.getLong("updated_at_ms"));
            }
        }
    }

    public record NotificationState(int unreadCount, long versionMs) {}

    public void refreshFromEntry(Connection c, SignedMessageEntry entry) throws SQLException {
        if (entry == null) return;
        refreshConversationPair(c, entry.getFromLogin(), entry.getToLogin());
    }

    private void refreshConversation(Connection c, String ownerLogin, String peerLogin) throws SQLException {
        DialogSummary summary = loadConversationSummary(c, ownerLogin, peerLogin);
        upsert(c, summary);
        if (summary.lastReadReceiptTimeMs() > 0) {
            syncMessagesToWatermark(c, summary.ownerLogin(), summary.peerLogin(), summary.lastReadReceiptTimeMs());
        }
    }

    private DialogSummary loadConversationSummary(Connection c, String ownerLogin, String peerLogin) throws SQLException {
        String cleanOwner = normalize(ownerLogin);
        String cleanPeer = normalize(peerLogin);
        if (cleanOwner.isEmpty() || cleanPeer.isEmpty() || cleanOwner.equalsIgnoreCase(cleanPeer)) {
            return new DialogSummary(cleanOwner, cleanPeer, "none", "", 0L, 0, 0L, System.currentTimeMillis(), false);
        }

        String relationFlag = resolveRelationFlag(c, cleanOwner, cleanPeer);
        long existingWatermark = loadExistingWatermark(c, cleanOwner, cleanPeer);

        String latestSql = """
            SELECT raw_block, time_ms
            FROM signed_messages
            WHERE (
                    (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                 OR (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                  )
              AND message_type IN (1, 2)
            ORDER BY time_ms DESC, revision_time_ms DESC, reencrypted_at_ms DESC, created_at_ms DESC, message_key DESC
            LIMIT 1
            """;
        String unreadSql = """
            SELECT COUNT(*)
            FROM signed_messages
            WHERE LOWER(from_login) = LOWER(?)
              AND LOWER(to_login) = LOWER(?)
              AND message_type = 1
              AND time_ms > ?
              AND (read_at_ms IS NULL OR read_at_ms <= 0)
            """;
        String contentReadSql = """
            SELECT MAX(read_at_ms)
            FROM signed_messages
            WHERE (
                    (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                 OR (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                  )
              AND message_type IN (1, 2)
              AND read_at_ms IS NOT NULL
              AND read_at_ms > 0
            """;
        String receiptWatermarkSql = """
            SELECT MAX(time_ms)
            FROM signed_messages
            WHERE (
                    (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                 OR (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                  )
              AND message_type IN (3, 4)
            """;

        String lastMessageBlobB64 = "";
        long lastMessageTimeMs = 0L;
        int unreadCount = 0;
        long lastReadReceiptTimeMs = existingWatermark;

        try (PreparedStatement ps = c.prepareStatement(latestSql)) {
            ps.setString(1, cleanOwner);
            ps.setString(2, cleanPeer);
            ps.setString(3, cleanPeer);
            ps.setString(4, cleanOwner);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    lastMessageTimeMs = rs.getLong("time_ms");
                    byte[] rawBlock = rs.getBytes("raw_block");
                    if (rawBlock != null && rawBlock.length > 0) {
                        lastMessageBlobB64 = Base64.getEncoder().encodeToString(rawBlock);
                    }
                }
            }
        }

        try (PreparedStatement ps = c.prepareStatement(contentReadSql)) {
            ps.setString(1, cleanOwner);
            ps.setString(2, cleanPeer);
            ps.setString(3, cleanPeer);
            ps.setString(4, cleanOwner);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long value = rs.getLong(1);
                    if (!rs.wasNull()) lastReadReceiptTimeMs = Math.max(lastReadReceiptTimeMs, value);
                }
            }
        }

        try (PreparedStatement ps = c.prepareStatement(receiptWatermarkSql)) {
            ps.setString(1, cleanOwner);
            ps.setString(2, cleanPeer);
            ps.setString(3, cleanPeer);
            ps.setString(4, cleanOwner);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long value = rs.getLong(1);
                    if (!rs.wasNull()) lastReadReceiptTimeMs = Math.max(lastReadReceiptTimeMs, value);
                }
            }
        }

        try (PreparedStatement ps = c.prepareStatement(unreadSql)) {
            ps.setString(1, cleanPeer);
            ps.setString(2, cleanOwner);
            ps.setLong(3, lastReadReceiptTimeMs);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) unreadCount = rs.getInt(1);
            }
        }

        return new DialogSummary(
                cleanOwner,
                cleanPeer,
                relationFlag,
                lastMessageBlobB64,
                lastMessageTimeMs,
                unreadCount,
                lastReadReceiptTimeMs,
                System.currentTimeMillis(),
                lastMessageTimeMs > 0 || unreadCount > 0 || lastReadReceiptTimeMs > 0
        );
    }

    private void upsert(Connection c, DialogSummary summary) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO dm_dialog_state (
                owner_login, peer_login, relation_flag, last_message_blob_b64,
                last_message_time_ms, unread_count, last_read_receipt_time_ms, updated_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (owner_login, peer_login) DO UPDATE SET
                relation_flag = EXCLUDED.relation_flag,
                last_message_blob_b64 = EXCLUDED.last_message_blob_b64,
                last_message_time_ms = EXCLUDED.last_message_time_ms,
                unread_count = EXCLUDED.unread_count,
                last_read_receipt_time_ms = EXCLUDED.last_read_receipt_time_ms,
                updated_at_ms = GREATEST(dm_dialog_state.updated_at_ms + 1, EXCLUDED.updated_at_ms)
            """)) {
            ps.setString(1, summary.ownerLogin());
            ps.setString(2, summary.peerLogin());
            ps.setString(3, normalizeRelationFlag(summary.relationFlag()));
            ps.setString(4, summary.lastMessageBlobB64());
            ps.setLong(5, summary.lastMessageTimeMs());
            ps.setInt(6, summary.unreadCount());
            ps.setLong(7, summary.lastReadReceiptTimeMs());
            ps.setLong(8, summary.updatedAtMs());
            ps.executeUpdate();
        }
    }

    private String resolveRelationFlag(Connection c, String ownerLogin, String peerLogin) throws SQLException {
        if (ConnectionsStateDAO.getInstance().hasOutgoingByRelTypeCanonical(c, ownerLogin, peerLogin, MsgSubType.CONNECTION_CLOSE_FRIEND)) {
            return "close_friend";
        }
        if (ConnectionsStateDAO.getInstance().hasOutgoingByRelTypeCanonical(c, ownerLogin, peerLogin, MsgSubType.CONNECTION_FRIEND)) {
            return "friend";
        }
        if (ConnectionsStateDAO.getInstance().hasOutgoingByRelTypeCanonical(c, ownerLogin, peerLogin, MsgSubType.CONNECTION_CONTACT)) {
            return "contact";
        }
        return "none";
    }

    private boolean hasAnyRow(Connection c) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT 1 FROM dm_dialog_state LIMIT 1")) {
            return rs.next();
        }
    }

    private List<PairItem> listConversationPairs(Connection c) throws SQLException {
        String sql = """
            SELECT DISTINCT owner_login, peer_login
            FROM (
                SELECT
                    m.target_login AS owner_login,
                    CASE
                        WHEN LOWER(m.target_login) = LOWER(m.to_login) THEN m.from_login
                        ELSE m.to_login
                    END AS peer_login
                FROM signed_messages m
                WHERE m.message_type IN (1, 2, 3, 4, 5, 6, 7, 8)

                UNION ALL

                SELECT m.from_login AS owner_login, m.to_login AS peer_login
                FROM signed_messages m
                WHERE m.message_type IN (5, 6, 7, 8)

                UNION ALL

                SELECT m.to_login AS owner_login, m.from_login AS peer_login
                FROM signed_messages m
                WHERE m.message_type IN (5, 6, 7, 8)
            ) pairs
            WHERE owner_login IS NOT NULL
              AND peer_login IS NOT NULL
              AND BTRIM(owner_login) <> ''
              AND BTRIM(peer_login) <> ''
              AND LOWER(owner_login) <> LOWER(peer_login)
            ORDER BY owner_login, peer_login
            """;
        List<PairItem> out = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String ownerLogin = rs.getString("owner_login");
                String peerLogin = rs.getString("peer_login");
                if (normalize(ownerLogin).isEmpty() || normalize(peerLogin).isEmpty()) continue;
                out.add(new PairItem(ownerLogin, peerLogin));
            }
        }
        return out;
    }

    private void addOrUpdateSummary(Map<String, DialogSummary> map, String ownerLogin, String peerLogin, String relationFlag, boolean hasDialog) {
        String owner = normalize(ownerLogin);
        String peer = normalize(peerLogin);
        if (owner.isEmpty() || peer.isEmpty() || owner.equalsIgnoreCase(peer)) return;
        String key = normKey(peer);
        DialogSummary current = map.get(key);
        if (current == null) {
            map.put(key, new DialogSummary(owner, peer, relationFlag, "", 0L, 0, 0L, System.currentTimeMillis(), hasDialog));
            return;
        }
        String nextRelation = current.relationFlag();
        if ("close_friend".equalsIgnoreCase(relationFlag) || "close_friend".equalsIgnoreCase(nextRelation)) {
            nextRelation = "close_friend";
        } else if ("friend".equalsIgnoreCase(relationFlag) || "friend".equalsIgnoreCase(nextRelation)) {
            nextRelation = "friend";
        } else if ("contact".equalsIgnoreCase(relationFlag) || "contact".equalsIgnoreCase(nextRelation)) {
            nextRelation = "contact";
        } else {
            nextRelation = normalizeRelationFlag(nextRelation);
        }
        map.put(key, new DialogSummary(
                current.ownerLogin().isEmpty() ? owner : current.ownerLogin(),
                peer,
                nextRelation,
                current.lastMessageBlobB64(),
                current.lastMessageTimeMs(),
                current.unreadCount(),
                current.lastReadReceiptTimeMs(),
                current.updatedAtMs(),
                current.hasDialog() || hasDialog
        ));
    }

    private void syncMessagesToWatermark(Connection c, String ownerLogin, String peerLogin, long watermark) throws SQLException {
        if (watermark <= 0) return;
        String cleanOwner = normalize(ownerLogin);
        String cleanPeer = normalize(peerLogin);
        if (cleanOwner.isEmpty() || cleanPeer.isEmpty() || cleanOwner.equalsIgnoreCase(cleanPeer)) return;
        try (PreparedStatement ps = c.prepareStatement("""
            UPDATE signed_messages
            SET read_at_ms = CASE
                WHEN read_at_ms IS NULL OR read_at_ms <= 0 THEN ?
                WHEN read_at_ms > ? THEN read_at_ms
                ELSE read_at_ms
            END
            WHERE (
                    (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                 OR (LOWER(from_login) = LOWER(?) AND LOWER(to_login) = LOWER(?))
                  )
              AND message_type IN (1, 2)
              AND time_ms <= ?
            """)) {
            ps.setLong(1, watermark);
            ps.setLong(2, watermark);
            ps.setString(3, cleanOwner);
            ps.setString(4, cleanPeer);
            ps.setString(5, cleanPeer);
            ps.setString(6, cleanOwner);
            ps.setLong(7, watermark);
            ps.executeUpdate();
        }
    }

    private long loadExistingWatermark(Connection c, String ownerLogin, String peerLogin) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
            SELECT last_read_receipt_time_ms
            FROM dm_dialog_state
            WHERE LOWER(owner_login) = LOWER(?)
              AND LOWER(peer_login) = LOWER(?)
            LIMIT 1
            """)) {
            ps.setString(1, ownerLogin);
            ps.setString(2, peerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0L;
                long value = rs.getLong(1);
                return rs.wasNull() ? 0L : value;
            }
        }
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private String normKey(String value) {
        return normalize(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeRelationFlag(String value) {
        String clean = normalize(value).toLowerCase(Locale.ROOT);
        if ("close_friend".equals(clean) || "friend".equals(clean) || "contact".equals(clean)) return clean;
        return "none";
    }

    public record DialogSummary(
            String ownerLogin,
            String peerLogin,
            String relationFlag,
            String lastMessageBlobB64,
            long lastMessageTimeMs,
            int unreadCount,
            long lastReadReceiptTimeMs,
            long updatedAtMs,
            boolean hasDialog
    ) {}

    private record PairItem(String ownerLogin, String peerLogin) {}
}
