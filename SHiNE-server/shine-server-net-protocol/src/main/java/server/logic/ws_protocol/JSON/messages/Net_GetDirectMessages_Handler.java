package server.logic.ws_protocol.JSON.messages;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser;
import server.logic.ws_protocol.JSON.messages.entyties.Net_GetDirectMessages_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_GetDirectMessages_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.SignedMessagesDAO;
import shine.db.dao.UserProfileStateDAO;
import shine.db.DbController;

import java.sql.Connection;
import shine.db.dao.DmDeliveryStateDAO;
import shine.db.entities.DmDeliveryStateEntry;
import shine.db.entities.SignedMessageEntry;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class Net_GetDirectMessages_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetDirectMessages_Handler.class);
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetDirectMessages_Request req = (Net_GetDirectMessages_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }
        if (req.getPeerLogin() == null || req.getPeerLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_FIELDS", "peerLogin обязателен");
        }

        int limit = req.getLimit() == null ? DEFAULT_LIMIT : req.getLimit();
        if (limit <= 0 || limit > MAX_LIMIT) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "BAD_LIMIT", "limit должен быть в диапазоне 1.." + MAX_LIMIT);
        }

        String login = ctx.getLogin().trim();
        String peerLogin = req.getPeerLogin().trim();
        long beforeTimeMs = req.getBeforeTimeMs() == null ? 0L : req.getBeforeTimeMs();
        String beforeMessageKey = req.getBeforeMessageKey() == null ? "" : req.getBeforeMessageKey().trim();
        long reencryptedBeforeMs = req.getReencryptedBeforeMs() == null ? 0L : req.getReencryptedBeforeMs();
        if (reencryptedBeforeMs < 0) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "BAD_REENCRYPTED_BEFORE", "reencryptedBeforeMs должен быть >= 0");
        }

        try {
            List<SignedMessageEntry> page = SignedMessagesDAO.getInstance().listConversationPage(
                    login,
                    peerLogin,
                    beforeTimeMs,
                    beforeMessageKey,
                    reencryptedBeforeMs,
                    limit + 1
            );

            boolean hasMore = page.size() > limit;
            if (hasMore) {
                page = new ArrayList<>(page.subList(0, limit));
            }
            Map<String, DmDeliveryStateEntry> deliveryByKey = DmDeliveryStateDAO.getInstance()
                    .listByOutgoingMessageKeys(page.stream()
                            .filter(entry -> entry.getMessageType() == SignedMessageBlock.TYPE_OUTGOING_COPY)
                            .map(SignedMessageEntry::getMessageKey)
                            .collect(Collectors.toList()));

            Net_GetDirectMessages_Response resp = new Net_GetDirectMessages_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(login);
            resp.setPeerLogin(peerLogin);
            resp.setLimit(limit);
            resp.setHasMore(hasMore);

            // Return a normalized peer card together with the dialog. This makes the
            // chat header self-contained even when /chat/<login> is opened directly.
            try (Connection c = DbController.getInstance().getConnection()) {
                UserProfileStateDAO.ProfileCard card = UserProfileStateDAO.getInstance().get(c, peerLogin);
                Net_GetDirectMessages_Response.PeerCard peer = new Net_GetDirectMessages_Response.PeerCard();
                peer.setLogin(peerLogin);
                peer.setFirstName(card.firstName());
                peer.setLastName(card.lastName());
                peer.setRelationType(UserProfileStateDAO.getInstance().getEffectiveRelationType(c, login, peerLogin));
                peer.setAccountRole(card.accountRole());
                peer.setShineStatus(card.shineStatus());
                peer.setAvatar(parseAvatar(card.avatarAr()));
                resp.setPeer(peer);
            }

            List<Net_GetDirectMessages_Response.MessageItem> items = new ArrayList<>();
            for (SignedMessageEntry entry : page) {
                Net_GetDirectMessages_Response.MessageItem item = new Net_GetDirectMessages_Response.MessageItem();
                item.setMessageKey(entry.getMessageKey());
                item.setBaseKey(entry.getBaseKey());
                item.setFromLogin(entry.getFromLogin());
                item.setToLogin(entry.getToLogin());
                item.setMessageType(entry.getMessageType());
                item.setTimeMs(entry.getTimeMs());
                item.setNonce(entry.getNonce());
                item.setRevisionTimeMs(entry.getRevisionTimeMs());
                item.setReencryptedAtMs(entry.getReencryptedAtMs());
                item.setCreatedAtMs(entry.getCreatedAtMs());
                item.setReadAtMs(entry.getReadAtMs());
                item.setBlobB64(Base64.getEncoder().encodeToString(entry.getRawBlock()));
                DmDeliveryStateEntry delivery = deliveryByKey.get(entry.getMessageKey());
                if (delivery != null) {
                    item.setDeliveryState(delivery.deliveryStateCode());
                }
                items.add(item);
            }
            resp.setMessages(items);

            if (hasMore && !items.isEmpty()) {
                Net_GetDirectMessages_Response.MessageItem last = items.get(items.size() - 1);
                resp.setNextBeforeTimeMs(last.getTimeMs());
                resp.setNextBeforeMessageKey(last.getMessageKey());
            }
            return resp;
        } catch (Exception e) {
            log.error("GetDirectMessages failed for login={} peerLogin={}", login, peerLogin, e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "INTERNAL_ERROR", "Внутренняя ошибка сервера");
        }
    }
    private static Net_GetDirectMessages_Response.Avatar parseAvatar(String value) {
        Net_GetDirectMessages_Response.Avatar out = new Net_GetDirectMessages_Response.Avatar();
        AvatarValueParser.Parsed parsed = AvatarValueParser.parse(value);
        if (!parsed.ok()) return out;
        out.setAr(parsed.ar());
        out.setPr(parsed.pr());
        return out;
    }


}
