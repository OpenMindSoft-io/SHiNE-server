package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportHistory_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportHistory_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Публичная постраничная история Stars из финализированного Helius-индекса. */
public final class Net_GetSupportHistory_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetSupportHistory_Handler.class);
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext context) {
        Net_GetSupportHistory_Request req = (Net_GetSupportHistory_Request) baseRequest;
        String login = req.getLogin() == null ? "" : req.getLogin().trim();
        if (login.isEmpty() || login.length() > 255 || login.chars().anyMatch(Character::isISOControl)) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "bad_login", "Некорректный логин");
        }
        int limit = req.getLimit() == null ? 20 : req.getLimit();
        int offset = req.getOffset() == null ? 0 : req.getOffset();
        if (limit < 1 || limit > 50 || offset < 0 || offset > 10_000) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "bad_pagination", "Некорректные параметры страницы истории");
        }
        Net_GetSupportHistory_Response response = new Net_GetSupportHistory_Response();
        response.setOp(req.getOp()); response.setRequestId(req.getRequestId());
        response.setStatus(WireCodes.Status.OK);
        response.setLogin(login); response.setReady(false);
        response.setTransfers(List.of()); response.setHasMore(false);
        try (Connection c = DbController.getInstance().getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT history_complete FROM solana_support_sync_state WHERE id=1");
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !rs.getBoolean(1)) return response;
            }
            response.setReady(true);
            List<Net_GetSupportHistory_Response.Transfer> entries = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT signature,instruction_index,slot,block_time,kind,sender_login,recipient_login,
                           amount_lamports,amount_star_cents,recipient_star_cents,dao_star_cents,target_type,
                           channel_block_number,channel_block_hash,message_block_number,message_block_hash
                    FROM solana_support_transfers
                    WHERE lower(sender_login)=? OR lower(recipient_login)=?
                    ORDER BY slot DESC, instruction_index DESC, signature DESC LIMIT ? OFFSET ?
                    """)) {
                String name = login.toLowerCase(Locale.ROOT);
                ps.setString(1, name); ps.setString(2, name);
                ps.setInt(3, limit + 1); ps.setInt(4, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Long time = rs.getObject(4) == null ? null : rs.getLong(4);
                        entries.add(new Net_GetSupportHistory_Response.Transfer(
                                rs.getString(1), rs.getInt(2), rs.getLong(3), time,
                                rs.getString(5), rs.getString(6), rs.getString(7),
                                rs.getBigDecimal(8).toBigIntegerExact().toString(),
                                rs.getBigDecimal(9).toBigIntegerExact().toString(),
                                rs.getBigDecimal(10).toBigIntegerExact().toString(),
                                rs.getBigDecimal(11).toBigIntegerExact().toString(),
                                rs.getInt(12),
                                rs.getBigDecimal(13) == null ? null : rs.getBigDecimal(13).toBigIntegerExact().toString(),
                                rs.getString(14),
                                rs.getBigDecimal(15) == null ? null : rs.getBigDecimal(15).toBigIntegerExact().toString(),
                                rs.getString(16)));
                    }
                }
            }
            response.setHasMore(entries.size() > limit);
            response.setTransfers(entries.size() > limit ? entries.subList(0, limit) : entries);
            return response;
        } catch (SQLException e) {
            log.error("GetSupportHistory failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR,
                    "support_history_unavailable", "История поддержки временно недоступна");
        }
    }
}
