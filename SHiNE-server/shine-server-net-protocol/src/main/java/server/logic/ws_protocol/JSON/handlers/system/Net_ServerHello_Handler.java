package server.logic.ws_protocol.JSON.handlers.system;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ServerHello_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ServerHello_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import utils.config.AppConfig;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Временное server-to-server представление без криптографической проверки.
 * Заявленный serverLogin принимается на доверии и привязывается к WS-контексту.
 */
public final class Net_ServerHello_Handler implements JsonMessageHandler {
    private static final int PROTOCOL_VERSION = 1;
    private static final List<String> CAPABILITIES = List.of(
            "dm-sync", "settings-sync", "block-sync", "connection-pool");

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_ServerHello_Request req = (Net_ServerHello_Request) baseRequest;
        String remoteLogin = normalize(req.getServerLogin());
        int remoteVersion = req.getProtocolVersion() == null ? 0 : req.getProtocolVersion();
        if (ctx == null) {
            return NetExceptionResponseFactory.error(
                    req, WireCodes.Status.BAD_REQUEST, "NO_CONNECTION_CONTEXT", "ServerHello требует WebSocket-контекст");
        }
        if (remoteLogin == null || remoteVersion <= 0) {
            return NetExceptionResponseFactory.error(
                    req, WireCodes.Status.BAD_REQUEST, "BAD_SERVER_HELLO", "serverLogin/protocolVersion обязательны");
        }

        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (req.getCapabilities() != null) {
            for (String capability : req.getCapabilities()) {
                String normalized = normalize(capability);
                if (normalized != null && unique.size() < 64) unique.add(normalized);
            }
        }
        ctx.setServerConnection(true);
        ctx.setRemoteServerLogin(remoteLogin);
        ctx.setRemoteServerProtocolVersion(remoteVersion);
        ctx.setRemoteServerCapabilities(new ArrayList<>(unique));

        Net_ServerHello_Response resp = new Net_ServerHello_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setAccepted(true);
        String localLogin = normalize(AppConfig.getInstance().getParam("server.SHiNE.login"));
        resp.setServerLogin(localLogin == null ? "" : localLogin);
        resp.setProtocolVersion(PROTOCOL_VERSION);
        resp.setCapabilities(CAPABILITIES);
        return resp;
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }
}
