package server.logic.ws_protocol.JSON.handlers.connections;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_AddCloseFriend_Request;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_AddCloseFriend_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.MsgSubType;
import shine.db.sql.CurrentUsersSql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class Net_AddCloseFriend_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_AddCloseFriend_Request req = (Net_AddCloseFriend_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }
        if (req.getToLogin() == null || req.getToLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "toLogin обязателен");
        }

        String from = ctx.getLogin();
        String toLogin = req.getToLogin().trim();
        if (from.equalsIgnoreCase(toLogin)) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "Нельзя добавить себя");
        }

        try (Connection c = shine.db.DbController.getInstance().getConnection()) {
            String canonicalTo = findCanonicalLogin(c, toLogin);
            if (canonicalTo == null) {
                return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT shine_can_personal_relation(?,?,10)")) {
                ps.setString(1, from); ps.setString(2, canonicalTo);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !rs.getBoolean(1)) return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "personal_relation_not_allowed", "Недопустимый тип связи");
                }
            }
            String targetBch = findPrimaryBlockchain(c, canonicalTo);
            if (targetBch == null) {
                return NetExceptionResponseFactory.error(req, 404, "BLOCKCHAIN_NOT_FOUND", "У пользователя нет blockchain");
            }

            // Idempotent insert for close-friend relation.
            // Rely on PostgreSQL ON CONFLICT DO NOTHING.
            byte[] targetHeaderHash = findHeaderHash(c, targetBch);
            if (targetHeaderHash == null || targetHeaderHash.length != 32) {
                return NetExceptionResponseFactory.error(req, 409, "HEADER_NOT_FOUND", "У целевого blockchain нет HEADER block 0");
            }
            insertCloseFriendIgnoreDuplicate(c, from, canonicalTo, targetBch, targetHeaderHash);

            Net_AddCloseFriend_Response resp = new Net_AddCloseFriend_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(from);
            resp.setToLogin(canonicalTo);
            resp.setRelation("close_friend");
            return resp;
        }
    }

    private String findCanonicalLogin(Connection c, String login) throws Exception {
        String sql = "SELECT login FROM " + CurrentUsersSql.usersSubquery("su")
                + " WHERE LOWER(login) = LOWER(?) LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("login") : null;
            }
        }
    }

    private String findPrimaryBlockchain(Connection c, String login) throws Exception {
        String sql = "SELECT blockchain_name FROM solana_user_pda_current WHERE LOWER(login)=LOWER(?) LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("blockchain_name") : null;
            }
        }
    }

    private byte[] findHeaderHash(Connection c, String blockchainName) throws Exception {
        String login = blockchainName.substring(0, blockchainName.lastIndexOf('-'));
        // Only fork1 owns HEADER #0 in segmented history.
        String sql = "SELECT block_hash FROM blocks_store WHERE LOWER(login)=LOWER(?) AND block_number=0 ORDER BY fork_number ASC LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBytes("block_hash") : null;
            }
        }
    }

    private void insertCloseFriendIgnoreDuplicate(Connection c,
                                                  String login,
                                                  String toLogin,
                                                  String toBchName,
                                                  byte[] targetHeaderHash) throws Exception {
        String sql = """
            INSERT INTO connections_state (
                login, rel_type, to_login, to_block_number, to_block_hash
            )
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (login, rel_type, to_login, to_block_number, to_block_hash) DO NOTHING
            """;

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            ps.setInt(2, MsgSubType.CONNECTION_CLOSE_FRIEND);
            ps.setString(3, toLogin);
            ps.setInt(4, 0);
            ps.setBytes(5, targetHeaderHash);
            ps.executeUpdate();
        }
    }
}
