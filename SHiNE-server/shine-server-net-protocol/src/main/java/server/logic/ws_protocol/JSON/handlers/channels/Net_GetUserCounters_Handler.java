package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetUserCounters_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetUserCounters_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;

import java.sql.Connection;

public class Net_GetUserCounters_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetUserCounters_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetUserCounters_Request req = (Net_GetUserCounters_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }
        String login = ctx.getLogin().trim();
        try (Connection c = DbController.getInstance().getConnection()) {
            UserCountersSupport.Snapshot s = UserCountersSupport.calculate(c, login);
            Net_GetUserCounters_Response r = new Net_GetUserCounters_Response();
            r.setOp(req.getOp());
            r.setRequestId(req.getRequestId());
            r.setStatus(WireCodes.Status.OK);
            r.setLogin(login);
            r.setDmUnreadCount(s.dmUnreadCount());
            r.setChannelsUnreadCount(s.channelsUnreadCount());
            r.setNotificationsUnreadCount(s.notificationsUnreadCount());
            r.setNotificationRepliesUnreadCount(s.repliesUnreadCount());
            r.setNotificationConnectionsUnreadCount(s.connectionsUnreadCount());
            r.setNotificationEventsUnreadCount(s.eventsUnreadCount());
            return r;
        } catch (Exception e) {
            log.error("GetUserCounters failed for {}", login, e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Не удалось получить счётчики");
        }
    }
}
