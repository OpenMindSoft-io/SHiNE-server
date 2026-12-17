package server.logic.ws_protocol.JSON.messages;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendSignal_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendSignal_Response;
import server.logic.ws_protocol.JSON.push.WebPushSender;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import server.logic.ws_protocol.JSON.utils.AuthKeyUtils;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.ActiveSessionsDAO;
import shine.db.dao.CurrentUsersDAO;
import shine.db.entities.ActiveSessionEntry;
import shine.db.entities.CurrentUserEntry;
import utils.crypto.Ed25519Util;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public class Net_SendSignal_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_SendSignal_Handler.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TARGET_MODE_SINGLE = "single_session";
    private static final String TARGET_MODE_ALL = "all_sessions";
    private static final long ALLOWED_SKEW_MS = 30_000L;
    private static final String SIGNAL_CALL_INVITE = "call_invite";
    private static final String SIGNAL_CALL_ACCEPT = "call_accept";
    private static final String SIGNAL_CALL_DECLINE_BUSY = "call_decline_busy";
    private static final String SIGNAL_CALL_TIMEOUT = "call_timeout";
    private static final String SIGNAL_CALL_HANGUP = "call_hangup";
    private static final String SIGNAL_CALL_CONNECT_START = "call_connect_start";

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_SendSignal_Request req = (Net_SendSignal_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getActiveSession() == null) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }

        String fromLogin = safe(ctx.getLogin());
        String fromSessionId = safe(ctx.getSessionId());
        ActiveSessionEntry activeSession = ctx.getActiveSession();

        String toRequest = safe(req.getToLogin());
        String targetMode = safe(req.getTargetMode()).toLowerCase();
        String targetSessionId = safe(req.getTargetSessionId());
        String signalType = safe(req.getSignalType());
        String signalRequestId = safe(req.getSignalRequestId());
        String data = req.getData() == null ? "" : req.getData();
        Long timeMs = req.getTimeMs();
        String sessionSignatureB64 = safe(req.getSessionSignatureB64());
        String clientSignatureB64 = safe(req.getClientSignatureB64());

        if (toRequest.isBlank() || signalType.isBlank() || signalRequestId.isBlank() || timeMs == null || sessionSignatureB64.isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "toLogin/targetMode/signalType/signalRequestId/timeMs/sessionSignatureB64 обязательны");
        }
        if (!TARGET_MODE_SINGLE.equals(targetMode) && !TARGET_MODE_ALL.equals(targetMode)) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_TARGET_MODE", "Поддерживаются targetMode=single_session или all_sessions");
        }
        if (TARGET_MODE_SINGLE.equals(targetMode) && targetSessionId.isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "Для single_session нужен targetSessionId");
        }
        if (TARGET_MODE_ALL.equals(targetMode) && !targetSessionId.isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "Для all_sessions нельзя передавать targetSessionId");
        }

        long nowMs = System.currentTimeMillis();
        if (Math.abs(nowMs - timeMs) > ALLOWED_SKEW_MS) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "TIME_SKEW", "Время клиента отличается от сервера более чем на 30 секунд");
        }

        CurrentUserEntry senderUser = ctx.getCurrentUser();
        if (senderUser == null || senderUser.getClientKey() == null || senderUser.getClientKey().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.SERVER_DATA_ERROR, "NO_CLIENT_KEY", "Для пользователя не найден client key");
        }

        CurrentUserEntry targetUser = CurrentUsersDAO.getInstance().getByLogin(toRequest);
        if (targetUser == null) {
            return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
        }
        String toLogin = safe(targetUser.getLogin());

        String digestB64;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digestB64 = Base64Ws.encode(digest.digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.warn("SendSignal: failed to hash signal data (fromLogin={}, signalType={})", fromLogin, signalType, e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_DATA", "Не удалось обработать data");
        }

        String sessionPreimage = buildSessionPreimage(fromLogin, fromSessionId, toLogin, targetMode, targetSessionId, signalType, signalRequestId, timeMs, digestB64);
        if (!verifySignature(activeSession.getSessionKey(), sessionPreimage, sessionSignatureB64, "sessionKey")) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_SESSION_SIGNATURE", "Некорректная подпись session key");
        }

        if (isCallSignalType(signalType) && clientSignatureB64.isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "CLIENT_SIGNATURE_REQUIRED", "Для call_* сигналов обязательна подпись client key");
        }

        if (!clientSignatureB64.isBlank()) {
            String clientPreimage = buildClientPreimage(fromLogin, fromSessionId, toLogin, targetMode, targetSessionId, signalType, signalRequestId, timeMs, digestB64);
            if (!verifySignature(senderUser.getClientKey(), clientPreimage, clientSignatureB64, "clientKey")) {
                return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_CLIENT_SIGNATURE", "Некорректная подпись client key");
            }
        }

        List<ConnectionContext> targets = resolveTargets(targetMode, toLogin, targetSessionId);
        boolean isCallAcceptSingleSession = TARGET_MODE_SINGLE.equals(targetMode) && SIGNAL_CALL_ACCEPT.equals(signalType);
        boolean isCallTerminalSingleSession = TARGET_MODE_SINGLE.equals(targetMode)
                && (SIGNAL_CALL_DECLINE_BUSY.equals(signalType)
                || SIGNAL_CALL_TIMEOUT.equals(signalType)
                || SIGNAL_CALL_HANGUP.equals(signalType));
        if (targets.isEmpty()) {
            String code = TARGET_MODE_SINGLE.equals(targetMode) ? "SESSION_NOT_FOUND" : "NO_TARGET_SESSIONS";
            String msg = TARGET_MODE_SINGLE.equals(targetMode) ? "Целевая сессия не найдена" : "Нет активных сессий для доставки сигнала";
            return NetExceptionResponseFactory.error(req, 404, code, msg);
        }

        List<String> deliveredSessionIds = new ArrayList<>();
        for (ConnectionContext targetCtx : targets) {
            String eventId = server.logic.ws_protocol.JSON.utils.NetIdGenerator.eventId("evt");
            ObjectNode payload = MAPPER.createObjectNode();
            payload.put("eventId", eventId);
            payload.put("fromLogin", fromLogin);
            payload.put("fromSessionId", fromSessionId);
            payload.put("toLogin", toLogin);
            payload.put("targetMode", targetMode);
            payload.put("targetSessionId", safe(targetCtx.getSessionId()));
            payload.put("signalType", signalType);
            payload.put("signalRequestId", signalRequestId);
            payload.put("data", data);
            payload.put("timeMs", timeMs);
            payload.put("sessionSignatureB64", sessionSignatureB64);
            payload.put("clientSignatureB64", clientSignatureB64);
            payload.put("dataSha256B64", digestB64);
            if (WsEventSender.sendEvent(targetCtx, "IncomingSignal", eventId, payload)) {
                deliveredSessionIds.add(safe(targetCtx.getSessionId()));
            }
        }

        if (deliveredSessionIds.isEmpty()) {
            return NetExceptionResponseFactory.error(req, 404, "DELIVERY_FAILED", "Не удалось доставить сигнал ни в одну целевую сессию");
        }

        if (isCallAcceptSingleSession) {
            notifyStopOnOtherSessions(
                    fromLogin,
                    fromSessionId,
                    fromLogin,
                    fromSessionId,
                    signalRequestId,
                    "accepted_on_other_device"
            );
        }

        if (isCallTerminalSingleSession) {
            String deliveredTargetSessionId = deliveredSessionIds.isEmpty() ? targetSessionId : deliveredSessionIds.get(0);
            String reason = "terminal_call_signal_" + signalType;
            notifyStopOnOtherSessions(
                    fromLogin,
                    fromSessionId,
                    fromLogin,
                    fromSessionId,
                    signalRequestId,
                    reason
            );
            notifyStopOnOtherSessions(
                    toLogin,
                    deliveredTargetSessionId,
                    fromLogin,
                    fromSessionId,
                    signalRequestId,
                    reason
            );
        }

        Net_SendSignal_Response resp = new Net_SendSignal_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setDeliveredCount(deliveredSessionIds.size());
        resp.setDeliveredSessionIds(deliveredSessionIds);
        resp.setDeliveredWsSessions(deliveredSessionIds.size());
        resp.setDeliveredFcmSessions(0);
        resp.setDeliveredWebPushSessions(0);
        return resp;
    }

    private static String buildSessionPreimage(String fromLogin,
                                               String fromSessionId,
                                               String toLogin,
                                               String targetMode,
                                               String targetSessionId,
                                               String signalType,
                                               String signalRequestId,
                                               long timeMs,
                                               String dataSha256B64) {
        return "SEND_SIGNAL_SESSION:"
                + fromLogin + ":"
                + fromSessionId + ":"
                + toLogin + ":"
                + targetMode + ":"
                + targetSessionId + ":"
                + signalType + ":"
                + signalRequestId + ":"
                + timeMs + ":"
                + dataSha256B64;
    }

    private static String buildClientPreimage(String fromLogin,
                                              String fromSessionId,
                                              String toLogin,
                                              String targetMode,
                                              String targetSessionId,
                                              String signalType,
                                              String signalRequestId,
                                              long timeMs,
                                              String dataSha256B64) {
        return "SEND_SIGNAL_CLIENT:"
                + fromLogin + ":"
                + fromSessionId + ":"
                + toLogin + ":"
                + targetMode + ":"
                + targetSessionId + ":"
                + signalType + ":"
                + signalRequestId + ":"
                + timeMs + ":"
                + dataSha256B64;
    }

    private static boolean isCallSignalType(String signalType) {
        return SIGNAL_CALL_INVITE.equals(signalType)
                || "call_ringing".equals(signalType)
                || SIGNAL_CALL_ACCEPT.equals(signalType)
                || SIGNAL_CALL_DECLINE_BUSY.equals(signalType)
                || SIGNAL_CALL_TIMEOUT.equals(signalType)
                || SIGNAL_CALL_HANGUP.equals(signalType)
                || SIGNAL_CALL_CONNECT_START.equals(signalType)
                || "call_offer".equals(signalType)
                || "call_answer".equals(signalType)
                || "call_ice".equals(signalType);
    }

    private static boolean verifySignature(String publicKeyValue, String preimage, String signatureB64, String fieldName) throws Exception {
        byte[] publicKey32 = AuthKeyUtils.parseEd25519PublicKey(publicKeyValue, fieldName);
        byte[] signature64 = Base64Ws.decodeLen(signatureB64, 64, "signatureB64");
        return Ed25519Util.verify(preimage.getBytes(StandardCharsets.UTF_8), signature64, publicKey32);
    }

    private static List<ConnectionContext> resolveTargets(String targetMode, String toLogin, String targetSessionId) {
        List<ConnectionContext> targets = new ArrayList<>();
        if (TARGET_MODE_SINGLE.equals(targetMode)) {
            ConnectionContext targetCtx = ActiveConnectionsRegistry.getInstance().getBySessionId(targetSessionId);
            if (targetCtx != null && toLogin.equalsIgnoreCase(safe(targetCtx.getLogin()))) {
                targets.add(targetCtx);
            }
            return targets;
        }

        Set<ConnectionContext> onlineTargets = ActiveConnectionsRegistry.getInstance().getByLogin(toLogin);
        onlineTargets.stream()
                .filter(item -> item != null && item.getWsSession() != null && item.getWsSession().isOpen())
                .sorted(Comparator.comparing(ConnectionContext::getSessionId, Comparator.nullsLast(String::compareTo)))
                .forEach(targets::add);
        return targets;
    }

    private void notifyStopOnOtherSessions(
            String targetLogin,
            String excludeSessionId,
            String fromLogin,
            String fromSessionId,
            String callId,
            String reason
    ) throws Exception {
        if (isBlank(targetLogin) || isBlank(callId)) {
            return;
        }

        Set<String> onlineSessionIds = new java.util.HashSet<>();
        Set<ConnectionContext> sameUserSessions = ActiveConnectionsRegistry.getInstance().getByLogin(targetLogin);
        for (ConnectionContext siblingCtx : sameUserSessions) {
            if (siblingCtx == null || siblingCtx.getWsSession() == null || !siblingCtx.getWsSession().isOpen()) continue;
            onlineSessionIds.add(safe(siblingCtx.getSessionId()));
            if (!isBlank(excludeSessionId) && excludeSessionId.equals(siblingCtx.getSessionId())) continue;

            String siblingEventId = server.logic.ws_protocol.JSON.utils.NetIdGenerator.eventId("evt");
            ObjectNode siblingPayload = MAPPER.createObjectNode();
            siblingPayload.put("eventId", siblingEventId);
            siblingPayload.put("fromLogin", fromLogin);
            siblingPayload.put("fromSessionId", fromSessionId);
            siblingPayload.put("toLogin", targetLogin);
            siblingPayload.put("targetMode", TARGET_MODE_SINGLE);
            siblingPayload.put("targetSessionId", safe(siblingCtx.getSessionId()));
            siblingPayload.put("signalType", SIGNAL_CALL_HANGUP);
            siblingPayload.put("signalRequestId", callId);
            siblingPayload.put("data", "{\"callId\":\"" + jsonEscape(callId) + "\",\"type\":150,\"data\":\"" + jsonEscape(reason) + "\"}");
            siblingPayload.put("timeMs", System.currentTimeMillis());
            WsEventSender.sendEvent(siblingCtx, "IncomingSignal", siblingEventId, siblingPayload);
        }

        List<ActiveSessionEntry> persistedSessions = ActiveSessionsDAO.getInstance().getByLogin(targetLogin);
        long sentAtMs = System.currentTimeMillis();
        for (ActiveSessionEntry session : persistedSessions) {
            String sessionId = safe(session.getSessionId());
            if (!isBlank(excludeSessionId) && excludeSessionId.equals(sessionId)) continue;
            if (!sessionId.isBlank() && onlineSessionIds.contains(sessionId)) continue;
            if (isBlank(session.getPushEndpoint()) || isBlank(session.getPushP256dhKey()) || isBlank(session.getPushAuthKey())) {
                continue;
            }
            String pushPayload = "{\"kind\":\"stop_call\""
                    + ",\"callId\":\"" + jsonEscape(callId) + "\""
                    + ",\"reason\":\"" + jsonEscape(reason) + "\""
                    + ",\"fromLogin\":\"" + jsonEscape(fromLogin) + "\""
                    + ",\"fromSessionId\":\"" + jsonEscape(fromSessionId) + "\""
                    + ",\"targetSessionId\":\"" + jsonEscape(sessionId) + "\""
                    + ",\"toLogin\":\"" + jsonEscape(targetLogin) + "\""
                    + ",\"sentAtMs\":" + sentAtMs
                    + "}";
            WebPushSender.sendBase64Payload(
                    session.getPushEndpoint(),
                    session.getPushP256dhKey(),
                    session.getPushAuthKey(),
                    pushPayload
            );
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') out.append("\\\\");
            else if (c == '"') out.append("\\\"");
            else if (c == '\n') out.append("\\n");
            else if (c == '\r') out.append("\\r");
            else if (c == '\t') out.append("\\t");
            else out.append(c);
        }
        return out.toString();
    }
}
