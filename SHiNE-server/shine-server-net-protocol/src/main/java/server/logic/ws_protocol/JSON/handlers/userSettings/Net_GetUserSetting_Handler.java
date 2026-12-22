package server.logic.ws_protocol.JSON.handlers.userSettings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_GetUserSetting_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_GetUserSetting_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.UserSettingsDAO;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserSettingEntry;

import java.sql.Connection;

public class Net_GetUserSetting_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetUserSetting_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetUserSetting_Request req = (Net_GetUserSetting_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.isRemoteAuthenticatedUser()
                || ctx.getLogin() == null || !ctx.getLogin().equalsIgnoreCase(req.getLogin())) {
            return NetExceptionResponseFactory.error(req, 403, "FORBIDDEN", "Требуется сеанс владельца");
        }
        if (req.getLogin() == null || req.getLogin().isBlank()
                || req.getSetting_type() == null
                || req.getSetting_key() == null || req.getSetting_key().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "Некорректные поля: login/setting_type/setting_key");
        }

        try (Connection c = DbController.getInstance().getConnection()) {
            String login = CurrentUsersDAO.getInstance().getByLogin(c, req.getLogin().trim()) != null
                    ? req.getLogin().trim()
                    : null;
            if (login == null) {
                return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
            }
            UserSettingEntry entry = UserSettingsDAO.getInstance().getByLoginTypeKey(c, login, req.getSetting_type(), req.getSetting_key().trim());
            if (entry == null || SettingsSnapshot.DELETED.equals(entry.getValueText())) {
                return NetExceptionResponseFactory.error(req, 404, "SETTING_NOT_FOUND", "Настройка не найдена");
            }

            Net_GetUserSetting_Response resp = new Net_GetUserSetting_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(entry.getLogin());
            resp.setSetting_type(entry.getSettingType());
            resp.setSetting_key(entry.getSettingKey());
            resp.setTime_ms(entry.getTimeMs());
            resp.setValue_text(entry.getValueText());
            resp.setValue_num(entry.getValueNum());
            resp.setClient_key(entry.getClientKey());
            resp.setSignature(entry.getSignature());
            return resp;
        } catch (Exception e) {
            log.error("GetUserSetting failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "INTERNAL_ERROR", "Внутренняя ошибка сервера");
        }
    }
}
