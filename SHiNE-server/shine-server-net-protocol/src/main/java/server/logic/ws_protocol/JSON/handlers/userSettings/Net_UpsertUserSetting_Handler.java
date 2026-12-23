package server.logic.ws_protocol.JSON.handlers.userSettings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_UpsertUserSetting_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_UpsertUserSetting_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.UserSettingsDAO;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserSettingEntry;
import utils.config.ShineSignatureConstants;
import utils.crypto.Ed25519Util;

import java.nio.charset.StandardCharsets;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.sql.Connection;
import java.sql.SQLException;

/** Приём и строгая проверка локальной пользовательской настройки. */
public class Net_UpsertUserSetting_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_UpsertUserSetting_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_UpsertUserSetting_Request req = (Net_UpsertUserSetting_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.isRemoteAuthenticatedUser()
                || ctx.getLogin() == null || !ctx.getLogin().equalsIgnoreCase(req.getLogin())) {
            return NetExceptionResponseFactory.error(req, 403, "FORBIDDEN", "Требуется сеанс владельца");
        }
        if (req.getLogin() == null || req.getLogin().isBlank()
                || req.getSetting_type() == null
                || req.getSetting_key() == null || req.getSetting_key().isBlank()
                || req.getTime_ms() == null || req.getTime_ms() <= 0
                || req.getClient_key() == null || req.getClient_key().isBlank()
                || req.getSignature() == null || req.getSignature().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS",
                    "Некорректные поля: login/setting_type/setting_key/time_ms/client_key/signature");
        }

        String login = req.getLogin().trim();
        int settingType = req.getSetting_type();
        String settingKey = req.getSetting_key().trim();
        long timeMs = req.getTime_ms();
        String valueText = req.getValue_text() == null ? "" : req.getValue_text();
        long valueNum = req.getValue_num() == null ? 0L : req.getValue_num();
        boolean deleting = "DeleteUserSetting".equals(req.getOp());
        if (deleting != SettingsSnapshot.DELETED.equals(valueText) || (deleting && valueNum != 0)) {
            return NetExceptionResponseFactory.error(req, 400, "BAD_DELETE", "Некорректная метка удаления");
        }
        if (!deleting && settingType == 2 && "ordered".equals(settingKey)
                && !SettingsSnapshot.validPins(valueText)) {
            return NetExceptionResponseFactory.error(req, 400, "BAD_PINS", "Допускается до пяти разных чатов");
        }
        String clientKeyB64 = req.getClient_key().trim();
        String signatureB64 = req.getSignature().trim();

        try {
            byte[] pubKey32;
            byte[] sig64;
            try {
                pubKey32 = Base64Ws.decodeLen(clientKeyB64, 32, "client_key");
                sig64 = Base64Ws.decodeLen(signatureB64, 64, "signature");
            } catch (IllegalArgumentException e) {
                return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                        "BAD_BASE64", "client_key/signature должны быть Base64");
            }

            String signText = ShineSignatureConstants.USER_SETTINGS_PREFIX
                    + escapePart(login) + '|'
                    + settingType + '|'
                    + escapePart(settingKey) + '|'
                    + timeMs + '|'
                    + escapePart(valueText) + '|'
                    + valueNum;

            try (Connection c = DbController.getInstance().getConnection()) {
                CurrentUserEntry user = CurrentUsersDAO.getInstance().getByLogin(c, login);
                if (user == null) {
                    return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
                }
                String userClientKey = user.getClientKey();
                if (userClientKey == null || userClientKey.isBlank()) {
                    return NetExceptionResponseFactory.error(req, WireCodes.Status.SERVER_DATA_ERROR,
                            "USER_DEVICE_KEY_EMPTY", "У пользователя не задан clientKey в БД");
                }
                if (!userClientKey.trim().equals(clientKeyB64)) {
                    return NetExceptionResponseFactory.error(req, 403,
                            "DEVICE_KEY_MISMATCH", "client_key не соответствует пользователю");
                }
                if (!Ed25519Util.verify(signText.getBytes(StandardCharsets.UTF_8), sig64, pubKey32)) {
                    return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                            "INVALID_SIGNATURE", "Подпись настройки не прошла проверку");
                }

                UserSettingEntry entry = new UserSettingEntry(
                        login, settingType, settingKey, timeMs,
                        valueText, valueNum, clientKeyB64, signatureB64);
                if (!login.equals(user.getLogin())) {
                    return NetExceptionResponseFactory.error(req, 400, "BAD_LOGIN", "Используйте регистр логина владельца");
                }
                var dao = UserSettingsDAO.getInstance();
                String hash;
                c.setAutoCommit(false);
                try {
                    try (var lock = c.prepareStatement("SELECT pg_advisory_xact_lock(hashtext(?))")) {
                        lock.setString(1, "settings:" + login);
                        lock.execute();
                    }
                    var previous = dao.getByLoginTypeKey(c, login, settingType, settingKey);
                    String base = previous == null ? "" : previous.getSignature();
                    if ((req.getBase_signature() != null && !req.getBase_signature().equals(base))
                            || dao.upsertIfNewer(c, entry) == 0) {
                        c.rollback();
                        return NetExceptionResponseFactory.error(req, 409, "SETTING_CONFLICT", "Настройка изменилась");
                    }
                    hash = SettingsSnapshot.hash(dao.getByLogin(c, login));
                    c.commit();
                } catch (Exception failure) {
                    c.rollback();
                    throw failure;
                }
                var event = JsonNodeFactory.instance.objectNode().put("settings_hash", hash);
                for (var target : ActiveConnectionsRegistry.getInstance().getByLogin(login)) {
                    if (target.isAuthenticatedUser() && !target.isRemoteAuthenticatedUser()
                            && login.equalsIgnoreCase(target.getLogin())) {
                        WsEventSender.sendEvent(target, "UserSettingsChanged", java.util.UUID.randomUUID().toString(), event);
                    }
                }

                Net_UpsertUserSetting_Response resp = new Net_UpsertUserSetting_Response();
                resp.setOp(req.getOp());
                resp.setRequestId(req.getRequestId());
                resp.setStatus(WireCodes.Status.OK);
                resp.setLogin(login);
                resp.setSetting_type(settingType);
                resp.setSetting_key(settingKey);
                resp.setTime_ms(timeMs);
                return resp;
            }
        } catch (SQLException e) {
            log.error("UpsertUserSetting DB error", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.SERVER_DATA_ERROR,
                    "DB_ERROR", "Ошибка БД");
        } catch (Exception e) {
            log.error("UpsertUserSetting failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR,
                    "INTERNAL_ERROR",
                    NetExceptionResponseFactory.detailedMessage(
                            "Внутренняя ошибка сервера при UpsertUserSetting", e));
        }
    }

    private static String escapePart(String value) {
        String s = String.valueOf(value == null ? "" : value);
        return s.replace("\\", "\\\\").replace("|", "\\|");
    }
}
