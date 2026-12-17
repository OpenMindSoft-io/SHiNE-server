package shine.db.dao;

import shine.db.DbController;
import shine.db.entities.UserSettingEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Локальное хранение подписанных пользовательских настроек.
 * Запись уникальна по login + setting_type + setting_key и обновляется только
 * более новым time_ms. Межсерверной репликации настроек нет.
 */
public final class UserSettingsDAO {
    private static volatile UserSettingsDAO instance;
    private final DbController db = DbController.getInstance();

    private UserSettingsDAO() {}

    public static UserSettingsDAO getInstance() {
        if (instance == null) {
            synchronized (UserSettingsDAO.class) {
                if (instance == null) instance = new UserSettingsDAO();
            }
        }
        return instance;
    }

    public int upsertIfNewer(Connection c, UserSettingEntry e) throws SQLException {
        String sql = """
            INSERT INTO user_settings (
                login, setting_type, setting_key, time_ms,
                value_text, value_num, client_key, signature
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (login, setting_type, setting_key)
            DO UPDATE SET
                time_ms    = EXCLUDED.time_ms,
                value_text = EXCLUDED.value_text,
                value_num  = EXCLUDED.value_num,
                client_key = EXCLUDED.client_key,
                signature  = EXCLUDED.signature
            WHERE user_settings.time_ms < EXCLUDED.time_ms
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, e.getLogin());
            ps.setInt(2, e.getSettingType());
            ps.setString(3, e.getSettingKey());
            ps.setLong(4, e.getTimeMs());
            ps.setString(5, e.getValueText() == null ? "" : e.getValueText());
            ps.setLong(6, e.getValueNum());
            if (e.getClientKey() == null || e.getClientKey().isBlank()) ps.setNull(7, Types.VARCHAR);
            else ps.setString(7, e.getClientKey());
            if (e.getSignature() == null || e.getSignature().isBlank()) ps.setNull(8, Types.VARCHAR);
            else ps.setString(8, e.getSignature());
            return ps.executeUpdate();
        }
    }

    public UserSettingEntry getByLoginTypeKey(
            Connection c, String login, int settingType, String settingKey
    ) throws SQLException {
        String sql = """
            SELECT login, setting_type, setting_key, time_ms,
                   value_text, value_num, client_key, signature
            FROM user_settings
            WHERE LOWER(login) = LOWER(?) AND setting_type = ? AND setting_key = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            ps.setInt(2, settingType);
            ps.setString(3, settingKey);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public List<UserSettingEntry> getByLogin(Connection c, String login) throws SQLException {
        String sql = """
            SELECT login, setting_type, setting_key, time_ms,
                   value_text, value_num, client_key, signature
            FROM user_settings
            WHERE LOWER(login) = LOWER(?)
            ORDER BY time_ms DESC, setting_type ASC, setting_key ASC
            """;
        List<UserSettingEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapRow(rs));
            }
        }
        return out;
    }

    public List<UserSettingEntry> getByLogin(String login) throws SQLException {
        try (Connection c = db.getConnection()) {
            return getByLogin(c, login);
        }
    }

    private static UserSettingEntry mapRow(ResultSet rs) throws SQLException {
        UserSettingEntry e = new UserSettingEntry();
        e.setLogin(rs.getString("login"));
        e.setSettingType(rs.getInt("setting_type"));
        e.setSettingKey(rs.getString("setting_key"));
        e.setTimeMs(rs.getLong("time_ms"));
        e.setValueText(rs.getString("value_text"));
        e.setValueNum(rs.getLong("value_num"));
        String clientKey = rs.getString("client_key");
        if (rs.wasNull()) clientKey = null;
        e.setClientKey(clientKey);
        String signature = rs.getString("signature");
        if (rs.wasNull()) signature = null;
        e.setSignature(signature);
        return e;
    }
}
