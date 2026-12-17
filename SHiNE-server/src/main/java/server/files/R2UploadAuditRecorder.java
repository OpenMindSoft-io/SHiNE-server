package server.files;

import jakarta.servlet.http.HttpServletRequest;
import shine.db.DbController;
import shine.db.dao.ActiveSessionsDAO;
import shine.db.entities.ActiveSessionEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Учёт выдачи разрешений R2. ВАЖНО: запись не удостоверяет завершённый PUT.
 * Не сохраняет исходные имена и MIME личных файлов.
 */
final class R2UploadAuditRecorder {
    private R2UploadAuditRecorder() {}

    static void record(HttpServletRequest request, boolean dm, String fileHash, long size, boolean exists)
            throws SQLException {
        // Заголовок используется только ПОСЛЕ проверки Ed25519-подписи в вызывающем servlet.
        String sessionId = request.getHeader("X-Shine-Session-Id");
        if (sessionId == null || sessionId.isBlank()) throw new SQLException("Upload session ID missing");
        String table = dm ? "dm_file_uploads" : "public_file_uploads";
        try (Connection connection = DbController.getInstance().getConnection()) {
            ActiveSessionEntry session = ActiveSessionsDAO.getInstance().getBySessionId(connection, sessionId.trim());
            if (session == null || session.getLogin() == null || session.getLogin().isBlank()) {
                throw new SQLException("Upload session missing for audit");
            }
            String sql = "INSERT INTO " + table
                    + " (user_login, file_hash, file_size_bytes, disposition) VALUES (?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, session.getLogin());
                statement.setString(2, fileHash);
                statement.setLong(3, size);
                statement.setString(4, exists ? "already_exists" : "upload_url_issued");
                statement.executeUpdate();
            }
        }
    }
}
