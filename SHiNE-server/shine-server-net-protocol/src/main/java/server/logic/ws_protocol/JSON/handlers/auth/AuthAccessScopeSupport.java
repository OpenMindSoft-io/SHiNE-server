package server.logic.ws_protocol.JSON.handlers.auth;

import server.logic.ws_protocol.JSON.ConnectionContext;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.UserAccessServersCurrentDAO;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserAccessServerRouteEntry;
import utils.config.AppConfig;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Единая серверная логика определения, является ли текущий сервер
 * домашним access server для пользователя.
 */
public final class AuthAccessScopeSupport {

    public static final String RESOLUTION_LOCAL = "LOCAL";
    public static final String RESOLUTION_REMOTE = "REMOTE";
    public static final String RESOLUTION_NOT_FOUND = "NOT_FOUND";
    public static final String RESOLUTION_NO_ACCESS_SERVER = "NO_ACCESS_SERVER";

    private static final String SERVER_LOGIN_CONFIG = "server.SHiNE.login";

    private AuthAccessScopeSupport() {}

    public static Resolution resolveLogin(String login) throws SQLException {
        String cleanLogin = login == null ? "" : login.trim();
        if (cleanLogin.isBlank()) {
            return new Resolution(RESOLUTION_NOT_FOUND, null, null, null);
        }

        CurrentUserEntry user = CurrentUsersDAO.getInstance().getByLogin(cleanLogin);
        if (user == null) {
            return new Resolution(RESOLUTION_NOT_FOUND, null, null, null);
        }

        UserAccessServerRouteEntry route =
                UserAccessServersCurrentDAO.getInstance().findPrimaryByUserLogin(user.getLogin());
        if (route == null) {
            return new Resolution(RESOLUTION_NO_ACCESS_SERVER, user, null, null);
        }

        String ownServerLogin = currentServerLogin();
        String routeServerLogin = normalize(route.getServerLogin());
        String resolution = ownServerLogin != null && ownServerLogin.equals(routeServerLogin)
                ? RESOLUTION_LOCAL
                : RESOLUTION_REMOTE;

        return new Resolution(resolution, user, route, ownServerLogin);
    }

    public static int connectionScopeForLogin(String login) throws SQLException {
        Resolution resolution = resolveLogin(login);
        return RESOLUTION_LOCAL.equals(resolution.resolution())
                ? ConnectionContext.USER_SERVER_SCOPE_LOCAL
                : ConnectionContext.USER_SERVER_SCOPE_REMOTE;
    }

    public static String connectionScopeName(int scope) {
        return scope == ConnectionContext.USER_SERVER_SCOPE_LOCAL ? "LOCAL" : "REMOTE";
    }

    public static String currentServerLogin() {
        return normalize(AppConfig.getInstance().getParam(SERVER_LOGIN_CONFIG));
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    public record Resolution(
            String resolution,
            CurrentUserEntry user,
            UserAccessServerRouteEntry primaryAccessServer,
            String currentServerLogin
    ) {}
}
