package shine.db.dao;

import shine.db.DbController;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Persistent discovery/import queue for individual ANS-104 SHiNE DataItems found through Arweave. */
public final class ArweaveBlockImportDAO {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_REJECTED = "REJECTED";

    public record QueueItem(byte[] dataItemId, long blockHeight,
                            byte[] rawDataItem, String status, String lastError,
                            long firstSeenAtMs, long updatedAtMs,
                            String parsedLogin, Integer parsedForkNumber, Integer parsedBlockNumber, byte[] parsedBlockHash,
                            boolean metadataValidated) {}

    private static volatile ArweaveBlockImportDAO instance;
    private final DbController db = DbController.getInstance();

    private ArweaveBlockImportDAO() {}

    public static ArweaveBlockImportDAO getInstance() {
        if (instance == null) {
            synchronized (ArweaveBlockImportDAO.class) {
                if (instance == null) instance = new ArweaveBlockImportDAO();
            }
        }
        return instance;
    }

    public long getLastBlockHeight() throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT last_block_height FROM arweave_block_sync_state WHERE id=1");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    public void setLastBlockHeight(long height, long nowMs) throws SQLException {
        String sql = """
            INSERT INTO arweave_block_sync_state(id,last_block_height,updated_at_ms)
            VALUES(1,?,?)
            ON CONFLICT(id) DO UPDATE SET last_block_height=EXCLUDED.last_block_height, updated_at_ms=EXCLUDED.updated_at_ms
            """;
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, Math.max(0L, height));
            ps.setLong(2, nowMs);
            ps.executeUpdate();
        }
    }

    /** Insert once. Existing IDs (including REJECTED) are deliberately not re-enqueued. */
    public boolean enqueueIfMissing(byte[] dataItemId, String rootTxId, long blockHeight, byte[] rawDataItem, long nowMs)
            throws SQLException {
        String sql = """
            INSERT INTO arweave_block_import_queue(
                data_item_id,root_tx_id,block_height,raw_data_item,status,last_error,first_seen_at_ms,updated_at_ms
            ) VALUES(?,?,?,?,?, '',?,?)
            ON CONFLICT(data_item_id) DO NOTHING
            """;
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBytes(1, dataItemId);
            ps.setString(2, rootTxId == null ? "" : rootTxId.trim());
            ps.setLong(3, blockHeight);
            ps.setBytes(4, rawDataItem);
            ps.setString(5, STATUS_PENDING);
            ps.setLong(6, nowMs);
            ps.setLong(7, nowMs);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean exists(byte[] dataItemId) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT 1 FROM arweave_block_import_queue WHERE data_item_id=? LIMIT 1")) {
            ps.setBytes(1, dataItemId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    public List<QueueItem> listPending(int limit) throws SQLException {
        int safeLimit = Math.max(1, Math.min(limit, 100_000));
        String sql = """
            SELECT data_item_id,block_height,raw_data_item,status,last_error,first_seen_at_ms,updated_at_ms,
                   parsed_login,parsed_fork_number,parsed_block_number,parsed_block_hash,metadata_validated
            FROM arweave_block_import_queue
            WHERE status=?
            ORDER BY block_height ASC, first_seen_at_ms ASC
            LIMIT ?
            """;
        List<QueueItem> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, STATUS_PENDING);
            ps.setInt(2, safeLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new QueueItem(
                            rs.getBytes("data_item_id"), rs.getLong("block_height"),
                            rs.getBytes("raw_data_item"), rs.getString("status"), rs.getString("last_error"),
                            rs.getLong("first_seen_at_ms"), rs.getLong("updated_at_ms"),
                            rs.getString("parsed_login"), (Integer) rs.getObject("parsed_fork_number"),
                            (Integer) rs.getObject("parsed_block_number"), rs.getBytes("parsed_block_hash"),
                            rs.getBoolean("metadata_validated")));
                }
            }
        }
        return out;
    }

    /** Persist cryptographically validated parse metadata used to order canonical replay. */
    public void markMetadataValidated(byte[] id, String login, int forkNumber, int blockNumber, byte[] blockHash, long nowMs)
            throws SQLException {
        String sql = """
            UPDATE arweave_block_import_queue
            SET parsed_login=?,parsed_fork_number=?,parsed_block_number=?,parsed_block_hash=?,metadata_validated=TRUE,
                last_error='',updated_at_ms=?
            WHERE data_item_id=? AND status=?
            """;
        try (Connection c=db.getConnection(); PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1, login); ps.setInt(2, forkNumber); ps.setInt(3, blockNumber); ps.setBytes(4, blockHash);
            ps.setLong(5, nowMs); ps.setBytes(6, id); ps.setString(7, STATUS_PENDING); ps.executeUpdate();
        }
    }

    /** Pending items with verified signatures/owner metadata, in deterministic logical replay order. */
    public List<QueueItem> listPendingValidated(int limit) throws SQLException {
        int safeLimit=Math.max(1,Math.min(limit,100_000));
        String sql="""
            SELECT data_item_id,block_height,raw_data_item,status,last_error,first_seen_at_ms,updated_at_ms,
                   parsed_login,parsed_fork_number,parsed_block_number,parsed_block_hash,metadata_validated
            FROM arweave_block_import_queue
            WHERE status=? AND metadata_validated=TRUE
            ORDER BY LOWER(parsed_login) ASC, parsed_block_number ASC, parsed_fork_number ASC, first_seen_at_ms ASC
            LIMIT ?
            """;
        List<QueueItem> out=new ArrayList<>();
        try(Connection c=db.getConnection();PreparedStatement ps=c.prepareStatement(sql)){
            ps.setString(1,STATUS_PENDING);ps.setInt(2,safeLimit);
            try(ResultSet rs=ps.executeQuery()){while(rs.next())out.add(new QueueItem(
                    rs.getBytes("data_item_id"),rs.getLong("block_height"),rs.getBytes("raw_data_item"),
                    rs.getString("status"),rs.getString("last_error"),rs.getLong("first_seen_at_ms"),rs.getLong("updated_at_ms"),
                    rs.getString("parsed_login"),(Integer)rs.getObject("parsed_fork_number"),(Integer)rs.getObject("parsed_block_number"),
                    rs.getBytes("parsed_block_hash"),rs.getBoolean("metadata_validated")));
            }
        }
        return out;
    }

    public void setPendingError(byte[] id, String error, long nowMs) throws SQLException {
        updateStatus(id, STATUS_PENDING, error, nowMs);
    }

    public void reject(byte[] id, String error, long nowMs) throws SQLException {
        updateStatus(id, STATUS_REJECTED, error, nowMs);
    }

    public void delete(byte[] id) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM arweave_block_import_queue WHERE data_item_id=?")) {
            ps.setBytes(1, id);
            ps.executeUpdate();
        }
    }

    private void updateStatus(byte[] id, String status, String error, long nowMs) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE arweave_block_import_queue SET status=?,last_error=?,updated_at_ms=? WHERE data_item_id=?")) {
            ps.setString(1, status);
            ps.setString(2, trimError(error));
            ps.setLong(3, nowMs);
            ps.setBytes(4, id);
            ps.executeUpdate();
        }
    }

    private static String trimError(String s) {
        String v = s == null ? "" : s.replace('\n',' ').replace('\r',' ').trim();
        return v.length() <= 500 ? v : v.substring(0,500);
    }
}
