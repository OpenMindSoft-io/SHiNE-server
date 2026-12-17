package server.logic.ws_protocol.JSON.handlers.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import server.logic.ws_protocol.JSON.utils.NetIdGenerator;
import server.ws.WsConnectionUtils;
import shine.db.dao.ActiveSessionsDAO;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Общая логика отзыва пользовательских сессий. */
public final class SessionRevocationSupport {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SessionRevocationSupport() {}

    public static List<String> deleteOtherSessions(Connection c, String login, String keepSessionId) throws SQLException {
        return ActiveSessionsDAO.getInstance().deleteOtherSessions(c, login, keepSessionId);
    }

    public static List<String> deleteOtherSessions(String login, String keepSessionId) throws SQLException {
        return ActiveSessionsDAO.getInstance().deleteOtherSessions(login, keepSessionId);
    }

    public static void revokeConnections(List<String> sessionIds, String reason, String closeReason) {
        if (sessionIds == null) return;
        for (String sessionId : sessionIds) {
            revokeConnection(sessionId, reason, closeReason);
        }
    }

    public static void revokeConnection(String sessionId, String reason, String closeReason) {
        ConnectionContext target = ActiveConnectionsRegistry.getInstance().getBySessionId(sessionId);
        if (target == null) return;
        String eventId = NetIdGenerator.eventId("evt");
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("eventId", eventId);
        payload.put("sessionId", sessionId);
        payload.put("reason", reason == null ? "session_revoked" : reason);
        payload.put("timeMs", System.currentTimeMillis());
        WsEventSender.sendEvent(target, "SessionRevoked", eventId, payload);
        WsConnectionUtils.closeConnection(target, 4000, closeReason == null ? "Session revoked" : closeReason);
    }
}
