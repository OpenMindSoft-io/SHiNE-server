package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportStats_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportStats_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;

/**
 * Публичные три суммы из локальной PostgreSQL без RPC на каждый профиль.
 * Индексатор формирует кеш только из финализированных on-chain донатов.
 */
public final class Net_GetSupportStats_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetSupportStats_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        var req = (Net_GetSupportStats_Request) baseRequest;
        String login = req.getLogin() == null ? "" : req.getLogin().trim();
        if (login.isEmpty() || login.length() > 255 || login.chars().anyMatch(c -> Character.isISOControl(c))) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "bad_login", "Некорректный логин");
        }
        var result = new Net_GetSupportStats_Response();
        result.setOp(req.getOp());
        result.setRequestId(req.getRequestId());
        result.setStatus(WireCodes.Status.OK);
        result.setLogin(login);
        result.setAvailable(false);
        result.setReady(false);
        result.setSupportSentStarCents("0");
        result.setSupportReceivedStarCents("0");
        result.setDaoDirectStarCents("0");
        try (Connection c = DbController.getInstance().getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT history_complete FROM solana_support_sync_state WHERE id=1")) {
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !rs.getBoolean(1)) return result;
                }
            }
            result.setReady(true);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT 1 FROM solana_user_pda_current WHERE normalized_login=? LIMIT 1")) {
                ps.setString(1, login.toLowerCase(Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return result; // Free-пользователю не придумываем статистику
                }
            }
            result.setAvailable(true);
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT support_sent, support_received, dao_direct
                    FROM solana_support_user_stats WHERE normalized_login=?
                    """)) {
                ps.setString(1, login.toLowerCase(Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        result.setSupportSentStarCents(rs.getBigDecimal(1).toBigIntegerExact().toString());
                        result.setSupportReceivedStarCents(rs.getBigDecimal(2).toBigIntegerExact().toString());
                        result.setDaoDirectStarCents(rs.getBigDecimal(3).toBigIntegerExact().toString());
                    }
                }
            }
            result.setReady(true);
            return result;
        } catch (SQLException failure) {
            log.error("GetSupportStats failed for {}", login, failure);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR,
                    "support_stats_unavailable", "Статистика поддержки недоступна");
        }
    }
}
