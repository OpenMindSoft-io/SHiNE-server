package server.logic.ws_protocol.JSON.handlers.auth;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ResolveLoginForAuth_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ResolveLoginForAuth_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserAccessServerRouteEntry;

public class Net_ResolveLoginForAuth_Handler implements JsonMessageHandler {

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) throws Exception {
        Net_ResolveLoginForAuth_Request req = (Net_ResolveLoginForAuth_Request) baseReq;
        String login = req.getLogin() == null ? "" : req.getLogin().trim();
        if (login.isBlank()) {
            return NetExceptionResponseFactory.error(
                    req, WireCodes.Status.BAD_REQUEST, "EMPTY_LOGIN", "Пустой login");
        }

        AuthAccessScopeSupport.Resolution resolved = AuthAccessScopeSupport.resolveLogin(login);

        Net_ResolveLoginForAuth_Response resp = new Net_ResolveLoginForAuth_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setResolution(resolved.resolution());

        CurrentUserEntry user = resolved.user();
        if (user != null) {
            resp.setLogin(user.getLogin());
        }

        UserAccessServerRouteEntry route = resolved.primaryAccessServer();
        if (route != null) {
            resp.setAccessServerLogin(route.getServerLogin());
            resp.setAccessServerUrl(route.getServerUrl());
        }
        return resp;
    }
}
