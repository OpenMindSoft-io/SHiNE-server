package server.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.messages.DmDeliveryRealtime;
import shine.db.dao.DmDeliveryStateDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.dao.UserAccessServersCurrentDAO;
import shine.db.entities.DmDeliveryStateEntry;
import shine.db.entities.SignedMessageEntry;
import shine.db.entities.UserAccessServerRouteEntry;
import utils.config.AppConfig;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Координатор доставки исходящей DM-пары на единственный первый access-сервер
 * получателя. Первая попытка выполняется до ответа клиенту, последующие —
 * пятисекундным воркером.
 */
public final class DmDeliveryCoordinator {
    private static final Logger log = LoggerFactory.getLogger(DmDeliveryCoordinator.class);
    private static final long[] ATTEMPT_OFFSETS_MS = {
            0L,
            30_000L,
            5L * 60_000L,
            25L * 60_000L,
            60L * 60_000L
    };
    private static final String SERVER_LOGIN_CONFIG = "server.SHiNE.login";
    private static final RemoteDmDeliveryClient REMOTE = new RemoteDmDeliveryClient();
    private static final DmDeliveryStateDAO DELIVERY_DAO = DmDeliveryStateDAO.getInstance();
    private static final SignedMessagesDAO MESSAGES_DAO = SignedMessagesDAO.getInstance();
    private static final UserAccessServersCurrentDAO ACCESS_DAO = UserAccessServersCurrentDAO.getInstance();

    private DmDeliveryCoordinator() {}

    public static List<DmDeliveryStateEntry> listDue(int limit) throws Exception {
        return DELIVERY_DAO.listDue(System.currentTimeMillis(), Math.max(1, limit));
    }

    public static void processDueEntry(DmDeliveryStateEntry snapshot) {
        if (snapshot == null) return;
        try {
            long now = System.currentTimeMillis();
            Long nextAttemptAtMs = nextAttemptAt(snapshot.getCreatedAtMs(), snapshot.getAttemptIndex() + 1);
            if (!DELIVERY_DAO.claimAttempt(snapshot, now, nextAttemptAtMs)) return;

            DmDeliveryStateEntry current = DELIVERY_DAO.getByEventId(snapshot.getEventId());
            if (current == null || current.isDelivered()
                    || current.getDeliveryState() == DmDeliveryStateEntry.FAILED) return;

            boolean finalAttempt = snapshot.getAttemptIndex() >= ATTEMPT_OFFSETS_MS.length - 1
                    || now >= current.getDeliveryExpiresAtMs();
            DmDeliveryStateEntry afterAttempt = attemptPrimaryRecipientRoute(
                    current, finalAttempt ? null : nextAttemptAtMs);

            if (finalAttempt && afterAttempt != null && !afterAttempt.isDelivered()) {
                afterAttempt = DELIVERY_DAO.finishAtExpiry(afterAttempt.getEventId(), System.currentTimeMillis());
            }
            DmDeliveryRealtime.notifySender(afterAttempt);
        } catch (Exception e) {
            log.warn("DM delivery attempt failed: eventId={}", snapshot.getEventId(), e);
        }
    }

    private static DmDeliveryStateEntry attemptPrimaryRecipientRoute(
            DmDeliveryStateEntry current,
            Long nextAttemptAtMs
    ) throws Exception {
        if (current == null) return null;
        UserAccessServerRouteEntry route = primaryRoute(current.getToLogin());
        String routesHash = routesHash(route);
        if (route == null) {
            return DELIVERY_DAO.updateAfterAttempt(
                    current.getEventId(), DmDeliveryStateEntry.ACCEPTED, null,
                    routesHash, nextAttemptAtMs, "RECIPIENT_ACCESS_SERVER_NOT_FOUND", System.currentTimeMillis());
        }

        SignedMessageEntry incoming = MESSAGES_DAO.getByMessageKey(current.getIncomingMessageKey());
        if (incoming == null || incoming.getRawBlock() == null) {
            return DELIVERY_DAO.updateAfterAttempt(
                    current.getEventId(), current.getDeliveryState(), current.getDeliveredServerLogin(),
                    routesHash, nextAttemptAtMs, "INCOMING_BLOB_NOT_FOUND", System.currentTimeMillis());
        }

        String routeLogin = normalize(route.getServerLogin());
        try {
            if (!routeLogin.equals(ownServerLogin())) {
                REMOTE.receiveIncomingMessage(
                        routeLogin,
                        route.getServerUrl(),
                        Base64.getEncoder().encodeToString(incoming.getRawBlock()),
                        ownServerLogin());
            }
            return DELIVERY_DAO.updateAfterAttempt(
                    current.getEventId(), DmDeliveryStateEntry.DELIVERED, routeLogin,
                    routesHash, nextAttemptAtMs, null, System.currentTimeMillis());
        } catch (Exception e) {
            log.info("DM recipient server unavailable: messageKey={} server={}",
                    current.getOutgoingMessageKey(), routeLogin);
            return DELIVERY_DAO.updateAfterAttempt(
                    current.getEventId(), DmDeliveryStateEntry.ACCEPTED, null,
                    routesHash, nextAttemptAtMs, compactError(e), System.currentTimeMillis());
        }
    }

    public static boolean isLocalAccessServer(String ownerLogin) throws Exception {
        UserAccessServerRouteEntry route = primaryRoute(ownerLogin);
        String own = ownServerLogin();
        return route != null && own != null && own.equals(normalize(route.getServerLogin()));
    }

    public static String currentServerLogin() {
        return ownServerLogin();
    }

    private static UserAccessServerRouteEntry primaryRoute(String ownerLogin) throws Exception {
        for (UserAccessServerRouteEntry route : ACCESS_DAO.listByUserLogin(ownerLogin)) {
            if (route == null || route.getServerUrl() == null || route.getServerUrl().isBlank()) continue;
            if (normalize(route.getServerLogin()) != null) return route;
        }
        return null;
    }

    private static String routesHash(UserAccessServerRouteEntry route) throws Exception {
        String normalized = route == null ? null : normalize(route.getServerLogin());
        String login = normalized == null ? "" : normalized;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(login.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(hash.length * 2);
        for (byte b : hash) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    private static Long nextAttemptAt(long createdAtMs, int nextAttemptIndex) {
        if (nextAttemptIndex < 0 || nextAttemptIndex >= ATTEMPT_OFFSETS_MS.length) return null;
        return createdAtMs + ATTEMPT_OFFSETS_MS[nextAttemptIndex];
    }

    private static String ownServerLogin() {
        return normalize(AppConfig.getInstance().getParam(SERVER_LOGIN_CONFIG));
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    private static String compactError(Exception e) {
        String text = String.valueOf(e == null ? "unknown" : e.getMessage());
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
