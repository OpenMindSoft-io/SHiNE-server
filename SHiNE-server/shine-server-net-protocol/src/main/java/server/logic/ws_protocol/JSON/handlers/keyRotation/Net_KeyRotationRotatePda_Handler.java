package server.logic.ws_protocol.JSON.handlers.keyRotation;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationRotatePda_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

/**
 * Фиксирует уже отправленную клиентом Solana-транзакцию ротации PDA.
 * Приватные ключи и подписанная транзакция через сервер не проходят: клиент передаёт только tx signature.
 */
public final class Net_KeyRotationRotatePda_Handler implements JsonMessageHandler {
    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationRotatePda_Request req = (Net_KeyRotationRotatePda_Request) baseReq;
        if (utils.config.ServerEnvironment.TEST_MODE)
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DISABLED", "Смена ключей в test5511 отключена");
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        String login = ctx.getLogin().trim();

        final String signature;
        try {
            signature = normalizeSolanaSignature(req.getPdaRotationSignature());
        } catch (IllegalArgumentException e) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_SOLANA_SIGNATURE", e.getMessage());
        }

        try {
            KeyRotationSessionEntry current = rotations.getActiveByLogin(login);
            if (current == null) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_ACTIVE", "Активная ротация отсутствует");
            }

            // Solana sync и rebuild работают независимо от уведомления клиента.
            // При повторе после подтверждённой PDA возвращаем реальный этап, а не 409.
            if (current.getStatus() == KeyRotationStatus.PDA_ROTATED
                    || current.getStatus() == KeyRotationStatus.REBUILDING_SERVER
                    || current.getStatus() == KeyRotationStatus.WALLET_MIGRATION
                    || current.getStatus() == KeyRotationStatus.MESSAGE_MIGRATION
                    || current.getStatus() == KeyRotationStatus.FINALIZING) {
                String stored = current.getPdaRotationSignature();
                if (stored != null && !stored.isBlank() && !stored.equals(signature)) {
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_PDA_SIGNATURE_CONFLICT",
                            "Для этой ротации уже сохранена другая Solana transaction signature");
                }
                var fresh = CurrentUsersDAO.getInstance().getByLogin(login);
                if (fresh != null) ctx.setCurrentUser(fresh);
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), current);
            }

            if (current.getStatus() == KeyRotationStatus.ROTATING_PDA) {
                String stored = current.getPdaRotationSignature();
                if (stored != null && !stored.isBlank() && !stored.equals(signature)) {
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_PDA_SIGNATURE_CONFLICT",
                            "Для этой ротации уже сохранена другая Solana transaction signature");
                }
                if (stored == null || stored.isBlank()) {
                    rotations.setPdaRotationSignature(current.getId(), signature);
                }
            } else if (current.getStatus() == KeyRotationStatus.CHAIN_READY) {
                current = rotations.beginPdaRotation(current.getId(), signature);
            } else {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_CHAIN_READY",
                        "PDA можно ротировать только после CHAIN_READY");
            }

            // Solana sync мог увидеть новое PDA ещё до этого API-вызова.
            KeyRotationSessionEntry confirmed = rotations.tryMarkPdaRotatedFromCurrentState(current.getId());
            rotations.clearError(current.getId());
            KeyRotationSessionEntry result = confirmed != null ? confirmed : rotations.getById(current.getId());
            if (result != null && result.getStatus() == KeyRotationStatus.PDA_ROTATED) {
                var fresh = CurrentUsersDAO.getInstance().getByLogin(login);
                if (fresh != null) ctx.setCurrentUser(fresh);
            }
            return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), result);
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_ROTATE_PDA_FAILED",
                    "Не удалось зафиксировать Solana-ротацию PDA");
        }
    }

    private static String normalizeSolanaSignature(String raw) {
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("pdaRotationSignature обязательна");
        String s = raw.trim();
        if (s.length() > 128) throw new IllegalArgumentException("Слишком длинная Solana transaction signature");
        final String alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
        for (int i = 0; i < s.length(); i++) {
            if (alphabet.indexOf(s.charAt(i)) < 0) {
                throw new IllegalArgumentException("Solana transaction signature должна быть Base58");
            }
        }
        return s;
    }
}
