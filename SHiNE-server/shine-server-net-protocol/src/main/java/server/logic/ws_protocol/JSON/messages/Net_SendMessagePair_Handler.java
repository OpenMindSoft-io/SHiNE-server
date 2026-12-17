package server.logic.ws_protocol.JSON.messages;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.UserCountersSupport;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendMessagePair_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendMessagePair_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import server.sync.DmDeliveryCoordinator;
import server.sync.DmFederationService;
import shine.db.dao.DmDeliveryStateDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.entities.DmDeliveryStateEntry;
import shine.db.entities.SignedMessageEntry;

import java.util.Arrays;
import java.util.Base64;

public class Net_SendMessagePair_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_SendMessagePair_Request req = (Net_SendMessagePair_Request) baseRequest;
        if (isBlank(req.getIncomingBlobB64()) || isBlank(req.getOutgoingBlobB64())) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "incomingBlobB64/outgoingBlobB64 обязательны");
        }

        final SignedMessageBlock incoming;
        final SignedMessageBlock outgoing;
        try {
            incoming = SignedMessagesCore.parseFromB64(req.getIncomingBlobB64());
            outgoing = SignedMessagesCore.parseFromB64(req.getOutgoingBlobB64());
            SignedMessagesCore.validatePair(incoming, outgoing);
            if (incoming.reencryptedAtMs != 0 || outgoing.reencryptedAtMs != 0) {
                throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");
            }
        } catch (IllegalArgumentException ex) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, ex.getMessage(), "Некорректный формат пары сообщений");
        }

        try {
            SignedMessagesCore.verifyUsersAndSignature(incoming);
            SignedMessagesCore.verifyUsersAndSignature(outgoing);
        } catch (IllegalArgumentException ex) {
            String code = ex.getMessage();
            int status = "USER_NOT_FOUND".equals(code) ? 404 : WireCodes.Status.UNVERIFIED;
            return NetExceptionResponseFactory.error(req, status, code, "Сообщение не прошло проверку");
        }

        SignedMessageEntry incomingEntry;
        SignedMessageEntry outgoingEntry;
        try {
            String originSessionId = (ctx != null && !isBlank(ctx.getSessionId())) ? ctx.getSessionId() : null;
            incomingEntry = SignedMessagesCore.toEntry(incoming, "SendMessagePair", originSessionId);
            outgoingEntry = SignedMessagesCore.toEntry(outgoing, "SendMessagePair", originSessionId);
        } catch (IllegalArgumentException ex) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, ex.getMessage(), "Некорректный payload подтверждения");
        }

        SignedMessagesDAO.ApplyStatus pairStatus;
        if (incoming.isContentType()) {
            pairStatus = SignedMessagesDAO.getInstance().upsertContentPair(
                    incomingEntry, outgoingEntry
            );
        } else {
            pairStatus = SignedMessagesDAO.getInstance().insertPairBothOrNothing(incomingEntry, outgoingEntry)
                    ? SignedMessagesDAO.ApplyStatus.APPLIED
                    : SignedMessagesDAO.ApplyStatus.DUPLICATE_OR_OLDER;
        }

        SignedMessagesRealtime.DeliveryCounters inCounters = new SignedMessagesRealtime.DeliveryCounters();
        if (pairStatus.applied()) {
            inCounters = SignedMessagesRealtime.deliverToRelevantSessions(incomingEntry, incoming);
        }

        String excludeSessionId = null;
        if (ctx != null && !isBlank(ctx.getLogin()) && outgoingEntry.getTargetLogin().equalsIgnoreCase(ctx.getLogin())) {
            excludeSessionId = ctx.getSessionId();
        }
        SignedMessagesRealtime.DeliveryCounters outCounters = new SignedMessagesRealtime.DeliveryCounters();
        if (pairStatus.applied()) {
            outCounters = SignedMessagesRealtime.deliverToRelevantSessions(outgoingEntry, outgoing, excludeSessionId);

            // SendMessagePair is also the local-server delivery path. Without this push,
            // a recipient on the same access server receives the DM but the toolbar
            // counter stays stale until the next explicit GetUserCounters refresh.
            UserCountersSupport.pushChanged(incoming.toLogin);
            if (!incoming.fromLogin.equalsIgnoreCase(incoming.toLogin)) {
                UserCountersSupport.pushChanged(incoming.fromLogin);
            }
        }

        if (pairStatus == SignedMessagesDAO.ApplyStatus.BLOCKED_BY_CONVERSATION_TOMBSTONE) {
            bounceConversationDeleteIfKnown(incoming.fromLogin, incoming.toLogin);
            return NetExceptionResponseFactory.error(req, 409, "BLOCKED_BY_CONVERSATION_TOMBSTONE", "Переписка уже удалена этой ревизией");
        }

        SignedMessageEntry storedOutgoing = SignedMessagesDAO.getInstance().getByMessageKey(outgoingEntry.getMessageKey());
        if (storedOutgoing == null || !Arrays.equals(storedOutgoing.getRawBlock(), outgoingEntry.getRawBlock())) {
            return NetExceptionResponseFactory.error(req, 409, "STALE_MESSAGE_REVISION", "На сервере уже есть более новая ревизия сообщения");
        }

        String eventId = DmDeliveryIds.forEntry(outgoingEntry);
        long nowMs = System.currentTimeMillis();
        long acceptedAtMs;
        acceptedAtMs = nowMs;
        long expiresAtMs = acceptedAtMs + 60L * 60L * 1000L;
        int initialState = DmDeliveryStateEntry.ACCEPTED;
        DmDeliveryStateEntry delivery = DmDeliveryStateDAO.getInstance().upsertPair(
                outgoingEntry.getMessageKey(), eventId, outgoingEntry.getBaseKey(),
                outgoingEntry.getFromLogin(), outgoingEntry.getToLogin(), incomingEntry.getMessageKey(),
                acceptedAtMs, expiresAtMs, initialState,
                null, null, false
        );

        if (delivery != null && pairStatus.applied()) {
            // Первая доставка на единственный access-сервер получателя
            // выполняется до ответа клиенту.
            DmDeliveryCoordinator.processDueEntry(delivery);
            delivery = DmDeliveryStateDAO.getInstance()
                    .getByOutgoingMessageKey(outgoingEntry.getMessageKey());
        }

        Net_SendMessagePair_Response resp = new Net_SendMessagePair_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setBaseKey(incomingEntry.getBaseKey());
        resp.setIncomingKey(incomingEntry.getMessageKey());
        resp.setOutgoingKey(outgoingEntry.getMessageKey());
        resp.setDeliveredWsSessions(inCounters.wsDelivered + outCounters.wsDelivered);
        resp.setDeliveredWebPushSessions(inCounters.pushDelivered + outCounters.pushDelivered);
        resp.setDeliveryState(delivery.deliveryStateCode());
        return resp;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private void bounceConversationDeleteIfKnown(String fromLogin, String toLogin) throws Exception {
        SignedMessageEntry tombstone = SignedMessagesDAO.getInstance().getLatestConversationDelete(fromLogin, toLogin);
        if (tombstone == null || tombstone.getRawBlock() == null || tombstone.getRawBlock().length == 0) return;
        DmFederationService.fanOutDeleteConversation(
                tombstone.getFromLogin(),
                tombstone.getToLogin(),
                tombstone.getMessageType(),
                Base64.getEncoder().encodeToString(tombstone.getRawBlock())
        );
    }
}
