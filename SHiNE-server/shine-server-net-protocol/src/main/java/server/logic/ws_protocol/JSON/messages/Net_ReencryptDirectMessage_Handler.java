package server.logic.ws_protocol.JSON.messages;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReencryptDirectMessage_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReencryptDirectMessage_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;
import shine.db.entities.SignedMessageEntry;

/** Сохраняет только локальную перешифрованную type=1/2 копию, без federation/delivery. */
public final class Net_ReencryptDirectMessage_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) throws Exception {
        Net_ReencryptDirectMessage_Request req = (Net_ReencryptDirectMessage_Request) baseReq;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }
        if (req.getBlobB64() == null || req.getBlobB64().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "blobB64 обязателен");
        }
        String login = ctx.getLogin().trim();
        KeyRotationSessionEntry rotation = KeyRotationSessionsDAO.getInstance().getActiveByLogin(login);
        if (rotation == null || rotation.getStatus() != KeyRotationStatus.MESSAGE_MIGRATION) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_MESSAGE_MIGRATION_REQUIRED",
                    "Перешифровка DM разрешена только на этапе MESSAGE_MIGRATION");
        }

        final SignedMessageBlock block;
        try {
            block = SignedMessagesCore.parseFromB64(req.getBlobB64());
            if (!block.isContentType()) throw new IllegalArgumentException("BAD_MESSAGE_TYPE");
            if (block.reencryptedAtMs != rotation.getUpdatedAtMs()) throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");
            boolean owned = block.messageType == SignedMessageBlock.TYPE_INCOMING_TEXT
                    ? login.equalsIgnoreCase(block.toLogin)
                    : login.equalsIgnoreCase(block.fromLogin);
            if (!owned) throw new IllegalArgumentException("MESSAGE_OF_ANOTHER_USER");
            SignedMessagesCore.verifyUsersAndSignature(block);
        } catch (IllegalArgumentException e) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, e.getMessage(),
                    "Некорректная локальная перешифрованная копия");
        }

        SignedMessageEntry entry = SignedMessagesCore.toEntry(block, "ReencryptDirectMessage", ctx.getSessionId());
        SignedMessagesDAO.ApplyStatus status = SignedMessagesDAO.getInstance().upsertReencryptedLocalCopy(entry);
        if (!status.applied()) {
            SignedMessageEntry stored = SignedMessagesDAO.getInstance().getByMessageKey(entry.getMessageKey());
            if (stored == null) {
                return NetExceptionResponseFactory.error(req, 404, "MESSAGE_NOT_FOUND", "Исходная локальная копия не найдена");
            }
            if (stored.getReencryptedAtMs() < entry.getReencryptedAtMs()) {
                return NetExceptionResponseFactory.error(req, 409, "STALE_MESSAGE_REVISION", "Локальная копия не была обновлена");
            }
        }

        Net_ReencryptDirectMessage_Response resp = new Net_ReencryptDirectMessage_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setMessageKey(entry.getMessageKey());
        resp.setReencryptedAtMs(entry.getReencryptedAtMs());
        return resp;
    }
}
