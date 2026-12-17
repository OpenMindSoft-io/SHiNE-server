package shine.db.dao;

import shine.db.DbController;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Состояние внешней публикации не влияет на уже принятую цепочку. */
public final class BlockPublicationsDAO {
    private static final BlockPublicationsDAO INSTANCE = new BlockPublicationsDAO();
    private final DbController db = DbController.getInstance();
    private BlockPublicationsDAO() {}
    public static BlockPublicationsDAO getInstance() { return INSTANCE; }

    public record Row(String login, int fork, int number, String coreId, String contentId,
                      byte[] coreHash, byte[] contentHash, String status, boolean contentConfirmed,
                      boolean coreConfirmed, long receivedAt, int attempts, String lastError) {}

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getString("login"), rs.getInt("fork_number"), rs.getInt("block_number"),
                rs.getString("core_id"), rs.getString("content_id"), rs.getBytes("core_hash"),
                rs.getBytes("content_hash"), rs.getString("status"),
                rs.getObject("content_confirmed_at_ms") != null, rs.getObject("core_confirmed_at_ms") != null,
                rs.getLong("first_received_at_ms"), rs.getInt("attempts"), rs.getString("last_error"));
    }

    public Row get(String login, int fork, int number) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT * FROM block_publications WHERE login=? AND fork_number=? AND block_number=?")) {
            ps.setString(1, login); ps.setInt(2, fork); ps.setInt(3, number);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? row(rs) : null; }
        }
    }

    public List<Row> pending(String login, int fork, int limit) throws SQLException {
        List<Row> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT * FROM block_publications WHERE login=? AND fork_number=? AND status <> 'ARWEAVE_CONFIRMED' AND status <> 'TURBO_CONFIRMED' ORDER BY block_number LIMIT ?")) {
            ps.setString(1, login); ps.setInt(2, fork); ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(row(rs)); }
        }
        return out;
    }

    public List<Row> due(int limit, long now) throws SQLException {
        List<Row> out = new ArrayList<>();
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT * FROM block_publications WHERE status <> 'ARWEAVE_CONFIRMED' AND status <> 'TURBO_CONFIRMED' AND (next_retry_at_ms IS NULL OR next_retry_at_ms<=?) ORDER BY first_received_at_ms LIMIT ?")) {
            ps.setLong(1, now); ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(row(rs)); }
        }
        return out;
    }

    public void attempted(Row r, String error, long now) throws SQLException {
        try (Connection c = db.getConnection()) {
          c.setAutoCommit(false);
          try (PreparedStatement ps = c.prepareStatement("""
                UPDATE block_publications SET attempts=attempts+1,last_attempt_at_ms=?,last_error=?,next_retry_at_ms=?
                WHERE login=? AND fork_number=? AND block_number=? AND status NOT IN ('TURBO_CONFIRMED','ARWEAVE_CONFIRMED')
                """)) {
            ps.setLong(1, now); ps.setString(2, error); ps.setLong(3, now + 30_000L);
            ps.setString(4, r.login()); ps.setInt(5, r.fork()); ps.setInt(6, r.number()); ps.executeUpdate();
          }
          try (PreparedStatement ps = c.prepareStatement("INSERT INTO block_publication_attempts(login,fork_number,block_number,attempted_at_ms,outcome) VALUES(?,?,?,?,?)")) {
            ps.setString(1, r.login()); ps.setInt(2, r.fork()); ps.setInt(3, r.number()); ps.setLong(4, now);
            ps.setString(5, error == null ? "client_report" : error); ps.executeUpdate();
          }
          c.commit();
        }
    }

    public void clientReported(Row r, String error, long now) throws SQLException {
        String status = error == null || error.isBlank() ? "TURBO_SUBMITTED" : "FAILED_RETRYABLE";
        try (Connection c = db.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE block_publications SET status=?,attempts=attempts+1,last_attempt_at_ms=?,last_error=?,next_retry_at_ms=?
                    WHERE login=? AND fork_number=? AND block_number=? AND status NOT IN ('TURBO_CONFIRMED','ARWEAVE_CONFIRMED')
                    """)) {
                ps.setString(1, status); ps.setLong(2, now); ps.setString(3, error);
                ps.setLong(4, now); ps.setString(5, r.login()); ps.setInt(6, r.fork()); ps.setInt(7, r.number());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO block_publication_attempts(login,fork_number,block_number,attempted_at_ms,outcome) VALUES(?,?,?,?,?)")) {
                ps.setString(1, r.login()); ps.setInt(2, r.fork()); ps.setInt(3, r.number()); ps.setLong(4, now);
                ps.setString(5, status + (error == null || error.isBlank() ? "" : ": " + error)); ps.executeUpdate();
            }
            c.commit();
        }
    }

    public void verified(Row r, boolean content, boolean core, long now) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("""
                UPDATE block_publications SET
                  content_confirmed_at_ms=CASE WHEN ? THEN COALESCE(content_confirmed_at_ms,?) ELSE content_confirmed_at_ms END,
                  core_confirmed_at_ms=CASE WHEN ? THEN COALESCE(core_confirmed_at_ms,?) ELSE core_confirmed_at_ms END,
                  status=CASE WHEN (content_confirmed_at_ms IS NOT NULL OR ?) AND (core_confirmed_at_ms IS NOT NULL OR ?)
                    THEN 'TURBO_CONFIRMED' ELSE 'PENDING_TURBO' END,
                  last_error=NULL,next_retry_at_ms=?
                WHERE login=? AND fork_number=? AND block_number=? AND status <> 'ARWEAVE_CONFIRMED'
                """)) {
            ps.setBoolean(1, content); ps.setLong(2, now); ps.setBoolean(3, core); ps.setLong(4, now);
            ps.setBoolean(5, content); ps.setBoolean(6, core); ps.setLong(7, now + 30_000L);
            ps.setString(8, r.login()); ps.setInt(9, r.fork()); ps.setInt(10, r.number()); ps.executeUpdate();
        }
    }

    public void arweaveConfirmed(String login, int fork, int number, long now) throws SQLException {
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement("""
                UPDATE block_publications SET status='ARWEAVE_CONFIRMED',arweave_confirmed_at_ms=?,
                  content_confirmed_at_ms=COALESCE(content_confirmed_at_ms,?),core_confirmed_at_ms=COALESCE(core_confirmed_at_ms,?)
                WHERE login=? AND fork_number=? AND block_number=?
                """)) {
            ps.setLong(1, now); ps.setLong(2, now); ps.setLong(3, now);
            ps.setString(4, login); ps.setInt(5, fork); ps.setInt(6, number); ps.executeUpdate();
        }
    }
}
