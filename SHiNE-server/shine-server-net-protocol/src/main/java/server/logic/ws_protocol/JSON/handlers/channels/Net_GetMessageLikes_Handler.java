package server.logic.ws_protocol.JSON.handlers.channels;
import server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageLikes_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageLikes_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class Net_GetMessageLikes_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetMessageLikes_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetMessageLikes_Request req = (Net_GetMessageLikes_Request) baseRequest;
        Net_GetMessageLikes_Request.MessageSelector message = req.getMessage();
        if (message == null || message.getBlockchainName() == null || message.getBlockchainName().isBlank()
                || message.getBlockNumber() == null || message.getBlockNumber() < 0
                || message.getBlockHash() == null || message.getBlockHash().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_fields", "Некорректные поля message");
        }

        final byte[] blockHash;
        try {
            blockHash = ChannelsReadSupport.hexToBytes(message.getBlockHash());
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_hash", "Некорректный blockHash");
        }
        if (blockHash == null || blockHash.length == 0) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_hash", "Некорректный blockHash");
        }

        try (Connection c = DbController.getInstance().getConnection()) {
            String sql = """
                SELECT rs.from_login,
                       COALESCE(ups.first_name, '') AS first_name,
                       COALESCE(ups.last_name, '') AS last_name,
                       COALESCE(ups.ava_ar, '') AS avatar_ar,
                       shine_is_primary(rs.from_login) AS is_primary,
                       COALESCE(ups.shine_status, 'unknown') AS shine_status
                FROM reactions_state rs
                LEFT JOIN user_profile_state ups ON LOWER(ups.login) = LOWER(rs.from_login)
                WHERE rs.reaction_type = 1
                  AND rs.last_sub_type = 1
                  AND shine_counts_total_like(rs.from_login)
                  AND LOWER(rs.to_login) = LOWER(?)
                  AND rs.to_block_number = ?
                  AND rs.to_block_hash = ?
                ORDER BY LOWER(rs.from_login)
                """;

            List<Net_GetMessageLikes_Response.UserItem> shining = new ArrayList<>();
            List<Net_GetMessageLikes_Response.UserItem> official = new ArrayList<>();
            List<Net_GetMessageLikes_Response.UserItem> others = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, loginFromChainName(message.getBlockchainName().trim()));
                ps.setInt(2, message.getBlockNumber());
                ps.setBytes(3, blockHash);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Net_GetMessageLikes_Response.UserItem user = new Net_GetMessageLikes_Response.UserItem();
                        user.setLogin(rs.getString("from_login"));
                        user.setFirstName(rs.getString("first_name"));
                        user.setLastName(rs.getString("last_name"));
                        var avatar = AvatarValueParser.parse(rs.getString("avatar_ar"));
                        user.setAvatarAr(avatar.ar());
                        user.setAvatarPr(avatar.pr());

                        boolean isOfficial = rs.getBoolean("is_primary");
                        boolean isShining = "shining".equalsIgnoreCase(rs.getString("shine_status"));
                        if (isOfficial && isShining) shining.add(user);
                        else if (isOfficial) official.add(user);
                        else others.add(user);
                    }

                    Net_GetMessageLikes_Response resp = new Net_GetMessageLikes_Response();
                    resp.setOp(req.getOp());
                    resp.setRequestId(req.getRequestId());
                    resp.setStatus(WireCodes.Status.OK);
                    resp.setShining(shining);
                    resp.setOfficial(official);
                    resp.setOthers(others);
                    resp.setTotal(shining.size() + official.size() + others.size());
                    resp.setTruncated(false);
                    return resp;
                }
            }
        } catch (Exception e) {
            log.error("GetMessageLikes failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Внутренняя ошибка сервера");
        }
    }
    private static String loginFromChainName(String bch) {
        if (bch == null) return null; int d=bch.lastIndexOf('-'); return d>0?bch.substring(0,d):bch;
    }

}
