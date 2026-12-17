package server.files;

import shine.db.DbController;
import utils.config.AppConfig;

import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * File domains are derived from the current access server's own Solana-synced
 * PDA address.  No R2 public-domain setting and no request Host header are used.
 */
final class R2FederatedPublicUrl {
    private static final Pattern DOMAIN = Pattern.compile("^[a-z0-9-]+(?:\\.[a-z0-9-]+)+$");

    private R2FederatedPublicUrl() {}

    static String forObject(String kind, String fileId) throws Exception {
        if (!"files".equals(kind) && !"dm-files".equals(kind)) {
            throw new IllegalArgumentException("Unexpected file domain kind");
        }
        String login = AppConfig.getInstance().getParam("server.SHiNE.login");
        if (login == null || login.isBlank()) {
            throw new IllegalStateException("server.SHiNE.login is not configured");
        }
        String sql = """
            SELECT server_address FROM solana_user_pda_current
            WHERE normalized_login = LOWER(BTRIM(?)) AND is_server = TRUE
              AND BTRIM(COALESCE(server_address, '')) <> ''
            LIMIT 1
            """;
        String raw;
        try (Connection connection = DbController.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, login);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new IllegalStateException("Local access-server address not synchronized yet");
                raw = rs.getString(1);
            }
        }
        String address = raw == null ? "" : raw.trim();
        if (!address.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) address = "https://" + address;
        URI uri = URI.create(address);
        String protocol = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!("https".equals(protocol) || "wss".equals(protocol) || "http".equals(protocol) || "ws".equals(protocol))
                || uri.getUserInfo() != null || uri.getHost() == null) {
            throw new IllegalStateException("Invalid server PDA address");
        }
        String domain = uri.getHost().toLowerCase(Locale.ROOT);
        if (!DOMAIN.matcher(domain).matches()) throw new IllegalStateException("Invalid access-server domain");
        return "https://" + kind + "." + domain + "/" + fileId;
    }
}
