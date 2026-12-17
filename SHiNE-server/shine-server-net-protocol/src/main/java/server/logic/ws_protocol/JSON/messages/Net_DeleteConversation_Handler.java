package server.logic.ws_protocol.JSON.messages;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DeleteConversation_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DeleteConversation_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import server.sync.DmFederationService;
import shine.db.dao.SignedMessagesDAO;
import shine.db.dao.DmDeliveryStateDAO;
import shine.db.entities.SignedMessageEntry;

public class Net_DeleteConversation_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_DeleteConversation_Request req = (Net_DeleteConversation_Request) baseRequest;
        if (isBlank(req.getBlobB64())) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "blobB64 обязателен");
        }

        final SignedMessageBlock block;
        try {
            block = SignedMessagesCore.parseFromB64(req.getBlobB64());
        } catch (IllegalArgumentException ex) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, ex.getMessage(), "Некорректный формат блока удаления переписки");
        }
        if (!block.isConversationDeleteType()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_MESSAGE_TYPE", "DeleteConversation принимает только типы 7/8");
        }

        try {
            SignedMessagesCore.verifyUsersAndSignature(block);
        } catch (IllegalArgumentException ex) {
            String code = ex.getMessage();
            int status = "USER_NOT_FOUND".equals(code) ? 404 : WireCodes.Status.UNVERIFIED;
            return NetExceptionResponseFactory.error(req, status, code, "Сообщение не прошло проверку");
        }

        SignedMessageEntry entry = SignedMessagesCore.toEntry(block, "DeleteConversation", null);
        SignedMessagesDAO.ApplyStatus status = SignedMessagesDAO.getInstance().applyDeleteConversation(entry);

        SignedMessagesRealtime.DeliveryCounters counters = new SignedMessagesRealtime.DeliveryCounters();
        if (status.applied()) {
            DmDeliveryStateDAO.getInstance().removeMissingMessages();
            counters = SignedMessagesRealtime.deliverToRelevantSessions(entry, block);
        }
        if (status.applied() && ctx != null && ctx.isAuthenticatedUser()) {
            DmFederationService.fanOutDeleteConversation(block.fromLogin, block.toLogin, block.messageType, req.getBlobB64().trim());
        }

        Net_DeleteConversation_Response resp = new Net_DeleteConversation_Response();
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

}
