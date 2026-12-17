package server.logic.ws_protocol.JSON.messages;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DmSyncBatch_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DmSyncBatch_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.DmSyncOutboxDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.dao.UserAccessServersCurrentDAO;
import shine.db.entities.DmSyncOutboxEntry;
import shine.db.entities.SignedMessageEntry;
import shine.db.entities.UserAccessServerRouteEntry;
import utils.config.AppConfig;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Pull синхронизация только событий synced=false с ACK предыдущей страницы. */
public class Net_DmSyncBatch_Handler implements JsonMessageHandler {
    private static final int DEFAULT_LIMIT = 500;
    private static final int MAX_LIMIT = 500;
    private static final int DEFAULT_MAX_BYTES = 3_000_000;
    private static final int MAX_BYTES_CAP = 5_000_000;
    private static final String SERVER_LOGIN_CONFIG = "server.SHiNE.login";

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_DmSyncBatch_Request req = (Net_DmSyncBatch_Request) baseRequest;
        String ownerLogin = normalizeOriginal(req.getOwnerLogin());
        if (ownerLogin == null) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "EMPTY_OWNER_LOGIN", "ownerLogin обязателен");
        }

        String ownServerLogin = normalize(AppConfig.getInstance().getParam(SERVER_LOGIN_CONFIG));
        if (ownServerLogin == null) {
            return NetExceptionResponseFactory.error(req, 500, "LOCAL_SERVER_NOT_CONFIGURED", "server.SHiNE.login не настроен");
        }
        if (!isLocalAccessServer(ownerLogin, ownServerLogin)) {
            return NetExceptionResponseFactory.error(req, 403, "LOCAL_SERVER_NOT_ACCESS_SERVER", "Локальный сервер не является access-сервером пользователя");
        }

        int limit = clamp(req.getLimit() == null ? DEFAULT_LIMIT : req.getLimit(), 1, MAX_LIMIT);
        int maxBytes = clamp(req.getMaxBytes() == null ? DEFAULT_MAX_BYTES : req.getMaxBytes(), 64_000, MAX_BYTES_CAP);
        long afterStoredAtMs = Math.max(0L, req.getAfterStoredAtMs() == null ? 0L : req.getAfterStoredAtMs());
        String afterMessageKey = req.getAfterMessageKey() == null ? "" : req.getAfterMessageKey().trim();

        if (req.getAckSyncIds() != null && req.getAckSyncIds().size() > MAX_LIMIT) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "TOO_MANY_ACKS", "ackSyncIds содержит слишком много элементов");
        }
        DmSyncOutboxDAO outbox = DmSyncOutboxDAO.getInstance();
        outbox.markSynced(ownerLogin, req.getAckSyncIds());
        List<DmSyncOutboxEntry> batch = outbox.listUnsynced(
                ownerLogin, afterStoredAtMs, afterMessageKey, limit);

        Net_DmSyncBatch_Response resp = new Net_DmSyncBatch_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setOwnerLogin(ownerLogin);
        resp.setLimit(limit);
        resp.setRawBytes(0);
        resp.setHasMore(false);
        resp.setNextStoredAtMs(afterStoredAtMs);
        resp.setNextMessageKey(afterMessageKey);

        List<Net_DmSyncBatch_Response.Item> items = new ArrayList<>();
        Base64.Encoder encoder = Base64.getEncoder();
        int rawBytes = 0;
        for (DmSyncOutboxEntry row : batch) {
            SignedMessageEntry primary = SignedMessagesDAO.getInstance().getByMessageKey(row.getPrimaryMessageKey());
            if (primary == null || primary.getRawBlock() == null) continue;
            SignedMessageEntry secondary = null;
            if (row.getSecondaryMessageKey() != null && !row.getSecondaryMessageKey().isBlank()) {
                secondary = SignedMessagesDAO.getInstance().getByMessageKey(row.getSecondaryMessageKey());
                if (secondary == null || secondary.getRawBlock() == null) continue;
            }
            int itemBytes = primary.getRawBlock().length + (secondary == null ? 0 : secondary.getRawBlock().length);
            if (!items.isEmpty() && rawBytes + itemBytes > maxBytes) {
                resp.setHasMore(true);
                break;
            }
            Net_DmSyncBatch_Response.Item item = new Net_DmSyncBatch_Response.Item();
            item.setSyncId(row.getEventId());
            item.setPrimaryMessageKey(row.getPrimaryMessageKey());
            item.setStoredAtMs(row.getCreatedAtMs());
            List<String> blobs = new ArrayList<>();
            if (secondary != null) blobs.add(encoder.encodeToString(secondary.getRawBlock()));
            blobs.add(encoder.encodeToString(primary.getRawBlock()));
            item.setBlobsB64(blobs);
            items.add(item);
            rawBytes += itemBytes;
            resp.setNextStoredAtMs(row.getCreatedAtMs());
            resp.setNextMessageKey(row.getPrimaryMessageKey());
        }
        if (!resp.isHasMore() && batch.size() >= limit) resp.setHasMore(true);
        resp.setRawBytes(rawBytes);
        resp.setItems(items);
        return resp;
    }

    private boolean isLocalAccessServer(String ownerLogin, String ownServerLogin) throws Exception {
        for (UserAccessServerRouteEntry route : UserAccessServersCurrentDAO.getInstance().listByUserLogin(ownerLogin)) {
            if (route == null || route.getServerLogin() == null) continue;
            if (ownServerLogin.equals(normalize(route.getServerLogin()))) return true;
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String s = value.trim().toLowerCase();
        return s.isEmpty() ? null : s;
    }

    private static String normalizeOriginal(String value) {
        if (value == null) return null;
        String s = value.trim();
        return s.isEmpty() ? null : s;
    }
}
