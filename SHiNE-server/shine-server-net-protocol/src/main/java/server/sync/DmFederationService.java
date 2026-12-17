package server.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import shine.db.dao.UserAccessServersCurrentDAO;
import shine.db.entities.UserAccessServerRouteEntry;
import utils.config.AppConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Доставка DM-tombstone на единственные access-серверы обеих сторон. */
public final class DmFederationService {
    private static final Logger log = LoggerFactory.getLogger(DmFederationService.class);
    private static final String CONFIG_KEY = "server.SHiNE.login";
    private static final RemoteDmDeliveryClient REMOTE = new RemoteDmDeliveryClient();

    private DmFederationService() {}

    public static void fanOutDeleteMessage(String fromLogin, String toLogin, int messageType, String blobB64) {
        fanOutSingleDelete(fromLogin, toLogin, messageType, blobB64, true);
    }

    public static void fanOutDeleteConversation(String fromLogin, String toLogin, int messageType, String blobB64) {
        fanOutSingleDelete(fromLogin, toLogin, messageType, blobB64, false);
    }

    private static void fanOutSingleDelete(
            String fromLogin,
            String toLogin,
            int messageType,
            String blobB64,
            boolean oneMessageDelete
    ) {
        try {
            Map<String, UserAccessServerRouteEntry> routes = new LinkedHashMap<>();
            putPrimaryRoute(routes, fromLogin);
            putPrimaryRoute(routes, toLogin);
            String ownServerLogin = ownServerLogin();
            for (UserAccessServerRouteEntry route : routes.values()) {
                if (isOwnServer(route, ownServerLogin)) continue;
                if (oneMessageDelete) {
                    REMOTE.deleteMessage(route.getServerLogin(), route.getServerUrl(), blobB64);
                } else {
                    REMOTE.deleteConversation(route.getServerLogin(), route.getServerUrl(), blobB64);
                }
            }
        } catch (Exception e) {
            log.warn("DM delete delivery failed: from={} to={} type={}",
                    fromLogin, toLogin, messageType, e);
        }
    }

    private static void putPrimaryRoute(Map<String, UserAccessServerRouteEntry> out, String ownerLogin)
            throws Exception {
        List<UserAccessServerRouteEntry> routes =
                UserAccessServersCurrentDAO.getInstance().listByUserLogin(ownerLogin);
        for (UserAccessServerRouteEntry route : routes) {
            if (route == null) continue;
            String login = normalize(route.getServerLogin());
            String address = route.getServerUrl() == null ? "" : route.getServerUrl().trim();
            if (login == null || address.isBlank()) continue;
            out.putIfAbsent(login, route);
            return;
        }
    }

    private static boolean isOwnServer(UserAccessServerRouteEntry route, String ownServerLogin) {
        return ownServerLogin != null
                && route != null
                && ownServerLogin.equals(normalize(route.getServerLogin()));
    }

    private static String ownServerLogin() {
        return normalize(AppConfig.getInstance().getParam(CONFIG_KEY));
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }
}
