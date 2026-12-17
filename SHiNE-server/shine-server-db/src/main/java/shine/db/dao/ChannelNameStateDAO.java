package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.ChannelNameStateEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public final class ChannelNameStateDAO {
    private static volatile ChannelNameStateDAO instance;
    private final DbController db = DbController.getInstance();

    private ChannelNameStateDAO() {}

    public static ChannelNameStateDAO getInstance() {
        if (instance == null) {
            synchronized (ChannelNameStateDAO.class) {
                if (instance == null) instance = new ChannelNameStateDAO();
            }
        }
        return instance;
    }

    public boolean existsByOwnerTypeAndSlug(Connection c, String ownerBchName, int channelTypeCode, String slug) throws SQLException {
        String sql = """
                SELECT 1
                FROM channel_names_state
                WHERE LOWER(owner_login) = LOWER(?) AND channel_type_code = ? AND slug = ?
                LIMIT 1
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginOf(ownerBchName));
            ps.setInt(2, channelTypeCode);
            ps.setString(3, slug);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean existsByOwnerTypeAndSlug(String ownerBchName, int channelTypeCode, String slug) throws SQLException {
        try (Connection c = db.getConnection()) {
            return existsByOwnerTypeAndSlug(c, ownerBchName, channelTypeCode, slug);
        }
    }

    public void clearAll(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM channel_names_state")) {
            ps.executeUpdate();
        }
    }

    public void insert(Connection c, ChannelNameStateEntry entry) throws SQLException {
        String sql = """
                INSERT INTO channel_names_state (
                    slug,
                    display_name,
                    channel_description,
                    owner_login,
                    owner_bch_name,
                    channel_type_code,
                    channel_type_version,
                    channel_root_block_number,
                    channel_root_block_hash,
                    created_at_ms,
                    ava_ar,
                    ava_pr,
                    ava_size,
                    meta_updated_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bindInsert(ps, entry);
            ps.executeUpdate();
        }
    }

    /**
     * Используется только при воспроизведении уже подписанной истории. В live AddBlock
     * дубликат имени запрещён; при replay блок всё же нужно сохранить, иначе цепочка
     * после него останется разорванной.
     */
    public void insertOrReplaceWithNewerRoot(Connection c, ChannelNameStateEntry entry) throws SQLException {
        String sql = """
                INSERT INTO channel_names_state (
                    slug, display_name, channel_description, owner_login, owner_bch_name,
                    channel_type_code, channel_type_version, channel_root_block_number,
                    channel_root_block_hash, created_at_ms, ava_ar, ava_pr, ava_size, meta_updated_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (owner_bch_name, channel_type_code, slug) DO UPDATE SET
                    display_name = EXCLUDED.display_name,
                    channel_description = EXCLUDED.channel_description,
                    owner_login = EXCLUDED.owner_login,
                    channel_type_version = EXCLUDED.channel_type_version,
                    channel_root_block_number = EXCLUDED.channel_root_block_number,
                    channel_root_block_hash = EXCLUDED.channel_root_block_hash,
                    created_at_ms = EXCLUDED.created_at_ms,
                    ava_ar = EXCLUDED.ava_ar,
                    ava_pr = EXCLUDED.ava_pr,
                    ava_size = EXCLUDED.ava_size,
                    meta_updated_at_ms = EXCLUDED.meta_updated_at_ms,
                    is_deleted = FALSE,
                    deleted_at_ms = 0,
                    deleted_block_number = NULL
                WHERE EXCLUDED.channel_root_block_number > channel_names_state.channel_root_block_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bindInsert(ps, entry);
            ps.executeUpdate();
        }
    }

    private static void bindInsert(PreparedStatement ps, ChannelNameStateEntry entry) throws SQLException {
        ps.setString(1, entry.getSlug());
        ps.setString(2, entry.getDisplayName());
        ps.setString(3, entry.getChannelDescription() == null ? "" : entry.getChannelDescription());
        ps.setString(4, entry.getOwnerLogin());
        ps.setString(5, entry.getOwnerBlockchainName());
        ps.setInt(6, entry.getChannelTypeCode());
        ps.setInt(7, entry.getChannelTypeVersion());
        ps.setInt(8, entry.getChannelRootBlockNumber());
        ps.setBytes(9, entry.getChannelRootBlockHash());
        ps.setLong(10, entry.getCreatedAtMs());
        ps.setString(11, entry.getAvaAr() == null ? "" : entry.getAvaAr());
        ps.setString(12, entry.getAvaPr() == null ? "" : entry.getAvaPr());
        ps.setLong(13, Math.max(0L, entry.getAvaSize()));
        ps.setLong(14, Math.max(0L, entry.getMetaUpdatedAtMs()));
    }

    public void updateMeta(Connection c, ChannelNameStateEntry entry) throws SQLException {
        String sql = """
                UPDATE channel_names_state
                SET display_name = ?,
                    channel_description = ?,
                    ava_ar = ?,
                    ava_pr = ?,
                    ava_size = ?,
                    meta_updated_at_ms = ?
                WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, entry.getDisplayName() == null ? "" : entry.getDisplayName());
            ps.setString(2, entry.getChannelDescription() == null ? "" : entry.getChannelDescription());
            ps.setString(3, entry.getAvaAr() == null ? "" : entry.getAvaAr());
            ps.setString(4, entry.getAvaPr() == null ? "" : entry.getAvaPr());
            ps.setLong(5, Math.max(0L, entry.getAvaSize()));
            ps.setLong(6, Math.max(0L, entry.getMetaUpdatedAtMs()));
            ps.setString(7, entry.getOwnerLogin());
            ps.setInt(8, entry.getChannelRootBlockNumber());
            ps.executeUpdate();
        }
    }

    public void insertAll(Connection c, List<ChannelNameStateEntry> entries) throws SQLException {
        for (ChannelNameStateEntry entry : entries) {
            insert(c, entry);
        }
    }

    public boolean updateDeletedState(Connection c, String ownerBchName, int rootBlockNumber, boolean deleted, long deletedAtMs, Integer deletedBlockNumber) throws SQLException {
        String sql = """
                UPDATE channel_names_state
                SET is_deleted = ?,
                    deleted_at_ms = ?,
                    deleted_block_number = ?
                WHERE LOWER(owner_login) = LOWER(?)
                  AND channel_root_block_number = ?
                  AND is_deleted IS DISTINCT FROM ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, deleted);
            ps.setLong(2, deleted ? Math.max(0L, deletedAtMs) : 0L);
            if (deleted && deletedBlockNumber != null) ps.setInt(3, deletedBlockNumber); else ps.setNull(3, java.sql.Types.INTEGER);
            ps.setString(4, loginOf(ownerBchName));
            ps.setInt(5, rootBlockNumber);
            ps.setBoolean(6, deleted);
            return ps.executeUpdate() > 0;
        }
    }
    public String getSlugByOwnerAndRoot(String ownerBchName, int rootBlockNumber) throws SQLException {
        String sql = "SELECT slug FROM channel_names_state WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number=? LIMIT 1";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginOf(ownerBchName));
            ps.setInt(2, rootBlockNumber);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static String loginOf(String bch){ if(bch==null)return ""; int d=bch.lastIndexOf('-'); return d>0?bch.substring(0,d):bch; }
}
