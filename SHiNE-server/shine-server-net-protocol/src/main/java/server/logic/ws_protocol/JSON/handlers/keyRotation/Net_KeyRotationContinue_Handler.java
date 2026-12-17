package server.logic.ws_protocol.JSON.handlers.keyRotation;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationContinue_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

/** Координирует реально выполненные wallet/DM этапы после rebuild. */
public final class Net_KeyRotationContinue_Handler implements JsonMessageHandler {
    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationContinue_Request req = (Net_KeyRotationContinue_Request) baseReq;
        if (utils.config.ServerEnvironment.TEST_MODE)
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DISABLED", "Смена ключей в test5511 отключена");
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        try {
            String login = ctx.getLogin().trim();
            KeyRotationSessionEntry current = rotations.getActiveByLogin(login);
            if (current == null) return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), null);

            if (current.getStatus() == KeyRotationStatus.WALLET_MIGRATION) {
                String walletStatus = String.valueOf(req.getWalletMigrationStatus() == null ? "" : req.getWalletMigrationStatus()).trim().toUpperCase();
                if (!"COMPLETE".equals(walletStatus) && !"SKIPPED".equals(walletStatus)) {
                    return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_WALLET_STATUS",
                            "walletMigrationStatus должен быть COMPLETE или SKIPPED");
                }
                rotations.setMigrationSubStatus(current.getId(), "wallet_migration_status", walletStatus);
                current = rotations.transition(current.getId(), KeyRotationStatus.WALLET_MIGRATION, KeyRotationStatus.MESSAGE_MIGRATION);
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), current);
            }
            if (current.getStatus() == KeyRotationStatus.MESSAGE_MIGRATION) {
                long remaining = SignedMessagesDAO.getInstance()
                        .countMessagesNeedingReencryption(login, current.getUpdatedAtMs());
                if (remaining > 0) {
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DM_PENDING",
                            "Остались неперешифрованные личные сообщения: " + remaining);
                }
                rotations.setMigrationSubStatus(current.getId(), "message_migration_status", "COMPLETE");
                current = rotations.transition(current.getId(), KeyRotationStatus.MESSAGE_MIGRATION, KeyRotationStatus.FINALIZING);
                current = rotations.transition(current.getId(), KeyRotationStatus.FINALIZING, KeyRotationStatus.COMPLETE);
                refreshCurrentUser(ctx, login);
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), current);
            }
            if (current.getStatus() == KeyRotationStatus.FINALIZING) {
                current = rotations.transition(current.getId(), KeyRotationStatus.FINALIZING, KeyRotationStatus.COMPLETE);
                refreshCurrentUser(ctx, login);
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), current);
            }
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_CONTINUE_NOT_ALLOWED",
                    "На текущем этапе продолжение этой операцией не требуется");
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_CONTINUE_FAILED",
                    "Не удалось продолжить смену ключей");
        }
    }


    private static void refreshCurrentUser(ConnectionContext ctx, String login) throws Exception {
        var fresh = CurrentUsersDAO.getInstance().getByLogin(login);
        if (fresh != null) ctx.setCurrentUser(fresh);
    }
}
