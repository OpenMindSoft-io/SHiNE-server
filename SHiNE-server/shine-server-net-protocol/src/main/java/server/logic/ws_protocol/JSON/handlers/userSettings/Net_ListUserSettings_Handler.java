package server.logic.ws_protocol.JSON.handlers.userSettings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_ListUserSettings_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_ListUserSettings_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.UserSettingsDAO;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserSettingEntry;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

public class Net_ListUserSettings_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_ListUserSettings_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_ListUserSettings_Request req = (Net_ListUserSettings_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.isRemoteAuthenticatedUser()
                || ctx.getLogin() == null || !ctx.getLogin().equalsIgnoreCase(req.getLogin())) {
            return NetExceptionResponseFactory.error(req, 403, "FORBIDDEN", "Требуется сеанс владельца");
        }
        if (req.getLogin() == null || req.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "Некорректные поля: login");
        }

        try (Connection c = DbController.getInstance().getConnection()) {
            String login = req.getLogin().trim();
            CurrentUserEntry user = CurrentUsersDAO.getInstance().getByLogin(c, login);
            if (user == null) {
                return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
            }

            List<UserSettingEntry> entries = UserSettingsDAO.getInstance().getByLogin(c, login);
            List<Net_ListUserSettings_Response.Item> items = new ArrayList<>();
            String hash = SettingsSnapshot.hash(entries);
            if (hash.equals(req.getSettings_hash())) entries = List.of();
            for (UserSettingEntry e : entries) {
                Net_ListUserSettings_Response.Item item = new Net_ListUserSettings_Response.Item();
                item.setLogin(e.getLogin());
                item.setSetting_type(e.getSettingType());
                item.setSetting_key(e.getSettingKey());
                item.setTime_ms(e.getTimeMs());
                item.setValue_text(e.getValueText());
                item.setValue_num(e.getValueNum());
                item.setClient_key(e.getClientKey());
                item.setSignature(e.getSignature());
                items.add(item);
            }

            Net_ListUserSettings_Response resp = new Net_ListUserSettings_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(user.getLogin());
            resp.setSettings_hash(hash);
            resp.setSettings(items);
            return resp;
        } catch (Exception e) {
            log.error("ListUserSettings failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "INTERNAL_ERROR", "Внутренняя ошибка сервера");
        }
    }
}
