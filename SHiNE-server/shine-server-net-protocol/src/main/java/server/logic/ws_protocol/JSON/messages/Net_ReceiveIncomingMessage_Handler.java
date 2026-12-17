package server.logic.ws_protocol.JSON.messages;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.UserCountersSupport;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReceiveIncomingMessage_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReceiveIncomingMessage_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import server.sync.DmDeliveryCoordinator;
import shine.db.dao.SignedMessagesDAO;
import shine.db.entities.SignedMessageEntry;

import java.util.Arrays;
import java.util.Base64;

public class Net_ReceiveIncomingMessage_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_ReceiveIncomingMessage_Request req = (Net_ReceiveIncomingMessage_Request) baseRequest;
        if (isBlank(req.getIncomingBlobB64())) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "incomingBlobB64 обязателен");
        }

        final SignedMessageBlock incoming;
        try {
            incoming = SignedMessagesCore.parseFromB64(req.getIncomingBlobB64());
        } catch (IllegalArgumentException ex) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, ex.getMessage(), "Некорректный формат входящего блока");
        }
        if (incoming.messageType != SignedMessageBlock.TYPE_INCOMING_TEXT
                && incoming.messageType != SignedMessageBlock.TYPE_READ_INCOMING) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_MESSAGE_TYPE", "API принимает только входящие типы 1/3");
        }

        // Перешифрованная локальная копия type=1 подписана уже получателем, а не исходным
        // отправителем. Она никогда не должна приходить через federation API; для неё есть
        // ReencryptDirectMessage, который дополнительно проверяет активную key rotation.
        if (incoming.messageType == SignedMessageBlock.TYPE_INCOMING_TEXT && incoming.reencryptedAtMs > 0) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "REENCRYPTED_DM_LOCAL_ONLY",
                    "Перешифрованный входящий DM принимается только через ReencryptDirectMessage");
        }

        try {
            SignedMessagesCore.verifyUsersAndSignature(incoming);
        } catch (IllegalArgumentException ex) {
            String code = ex.getMessage();
            int status = "USER_NOT_FOUND".equals(code) ? 404 : WireCodes.Status.UNVERIFIED;
            return NetExceptionResponseFactory.error(req, status, code, "Сообщение не прошло проверку");
        }

        if (!DmDeliveryCoordinator.isLocalAccessServer(incoming.toLogin)) {
            return NetExceptionResponseFactory.error(req, 403, "LOCAL_SERVER_NOT_ACCESS_SERVER", "Сервер не обслуживает получателя сообщения");
        }

        final SignedMessageEntry entry;
        try {
            entry = SignedMessagesCore.toEntry(incoming, "ReceiveIncomingMessage", null);
        } catch (IllegalArgumentException ex) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, ex.getMessage(), "Некорректный payload подтверждения");
        }

        SignedMessagesDAO.ApplyStatus status = incoming.isContentType()
                ? SignedMessagesDAO.getInstance().upsertIncomingCopy(entry)
                : SignedMessagesDAO.getInstance().insertIfAbsent(entry);
        SignedMessagesRealtime.DeliveryCounters counters = new SignedMessagesRealtime.DeliveryCounters();
        if (status.applied()) {
            counters = SignedMessagesRealtime.deliverToRelevantSessions(entry, incoming);
            UserCountersSupport.pushChanged(incoming.toLogin);
            UserCountersSupport.pushChanged(incoming.fromLogin);
        }
        if (status == SignedMessagesDAO.ApplyStatus.BLOCKED_BY_CONVERSATION_TOMBSTONE) {
            bounceConversationDeleteIfKnown(incoming.fromLogin, incoming.toLogin);
            return NetExceptionResponseFactory.error(req, 409, "BLOCKED_BY_CONVERSATION_TOMBSTONE", "Переписка уже удалена этой ревизией");
        }

        SignedMessageEntry stored = SignedMessagesDAO.getInstance().getByMessageKey(entry.getMessageKey());
        if (stored == null || !Arrays.equals(stored.getRawBlock(), entry.getRawBlock())) {
            return NetExceptionResponseFactory.error(req, 409, "STALE_MESSAGE_REVISION", "На сервере уже есть более новая ревизия сообщения");
        }
        Net_ReceiveIncomingMessage_Response resp = new Net_ReceiveIncomingMessage_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setMessageKey(entry.getMessageKey());
        resp.setBaseKey(entry.getBaseKey());
        resp.setDeliveredWsSessions(counters.wsDelivered);
        resp.setDeliveredWebPushSessions(counters.pushDelivered);
        return resp;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private void bounceConversationDeleteIfKnown(String fromLogin, String toLogin) throws Exception {
        SignedMessageEntry tombstone = SignedMessagesDAO.getInstance().getLatestConversationDelete(fromLogin, toLogin);
        if (tombstone == null || tombstone.getRawBlock() == null || tombstone.getRawBlock().length == 0) return;
        server.sync.DmFederationService.fanOutDeleteConversation(
                tombstone.getFromLogin(),
                tombstone.getToLogin(),
                tombstone.getMessageType(),
                Base64.getEncoder().encodeToString(tombstone.getRawBlock())
        );
    }
}
