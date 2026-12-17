package server.logic.ws_protocol.JSON.handlers.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CloseOtherSessions_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CloseOtherSessions_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;

import java.util.List;

/** Закрывает все остальные сессии пользователя одним запросом. */
public final class Net_CloseOtherSessions_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_CloseOtherSessions_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_CloseOtherSessions_Request req = (Net_CloseOtherSessions_Request) baseReq;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()
                || ctx.getSessionId() == null || ctx.getSessionId().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                    "NOT_AUTHENTICATED", "Операция доступна только для авторизованной сессии");
        }
        try {
            List<String> ids = SessionRevocationSupport.deleteOtherSessions(ctx.getLogin().trim(), ctx.getSessionId());
            SessionRevocationSupport.revokeConnections(ids, "closed_other_sessions",
                    "Session closed by CloseOtherSessions");
            Net_CloseOtherSessions_Response resp = new Net_CloseOtherSessions_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setClosedCount(ids.size());
            return resp;
        } catch (Exception e) {
            log.error("CloseOtherSessions failed login={}", ctx.getLogin(), e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.SERVER_DATA_ERROR,
                    "DB_ERROR", "Не удалось закрыть остальные сессии");
        }
    }
}
