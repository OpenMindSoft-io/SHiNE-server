package server.logic.ws_protocol.JSON.handlers.keyRotation;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationStatus_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

public final class Net_KeyRotationStatus_Handler implements JsonMessageHandler {
    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationStatus_Request req = (Net_KeyRotationStatus_Request) baseReq;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        try {
            String login = ctx.getLogin().trim();
            KeyRotationSessionEntry current = rotations.getActiveByLogin(login);
            if (current != null && isPdaAlreadyRotated(current.getStatus())) {
                refreshCurrentUser(ctx, login);
            }
            return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), current);
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_STATUS_FAILED",
                    "Не удалось прочитать состояние смены ключей");
        }
    }


    private static boolean isPdaAlreadyRotated(KeyRotationStatus status) {
        return status == KeyRotationStatus.PDA_ROTATED
                || status == KeyRotationStatus.REBUILDING_SERVER
                || status == KeyRotationStatus.WALLET_MIGRATION
                || status == KeyRotationStatus.MESSAGE_MIGRATION
                || status == KeyRotationStatus.FINALIZING
                || status == KeyRotationStatus.COMPLETE;
    }

    private static void refreshCurrentUser(ConnectionContext ctx, String login) throws Exception {
        var fresh = CurrentUsersDAO.getInstance().getByLogin(login);
        if (fresh != null) ctx.setCurrentUser(fresh);
    }
}
