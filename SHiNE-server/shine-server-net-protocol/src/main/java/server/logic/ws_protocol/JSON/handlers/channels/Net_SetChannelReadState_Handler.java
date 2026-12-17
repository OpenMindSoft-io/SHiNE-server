package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SetChannelReadState_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SetChannelReadState_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.MsgSubType;
import shine.db.dao.ChannelReadStateDAO;
import utils.config.ShineSignatureConstants;
import utils.crypto.Ed25519Util;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;

/** Accepts the signed client read watermark for one followed public channel. */
public final class Net_SetChannelReadState_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_SetChannelReadState_Handler.class);
    private static final long MAX_FUTURE_SKEW_MS = 5 * 60_000L;

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_SetChannelReadState_Request req = (Net_SetChannelReadState_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getCurrentUser() == null) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                    "NOT_AUTHENTICATED", "Требуется авторизация");
        }
        if (req.getLogin() == null || req.getLogin().isBlank()
                || req.getOwner_bch_name() == null || req.getOwner_bch_name().isBlank()
                || req.getChannel_name() == null || req.getChannel_name().isBlank()
                || req.getRead_count() == null || req.getRead_count() < 0
                || req.getTime_ms() == null || req.getTime_ms() <= 0
                || req.getClient_key() == null || req.getClient_key().isBlank()
                || req.getSignature() == null || req.getSignature().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "BAD_FIELDS", "Некорректные поля ChannelReadState");
        }

        String authenticatedLogin = String.valueOf(ctx.getCurrentUser().getLogin()).trim();
        String login = req.getLogin().trim();
        String ownerBch = req.getOwner_bch_name().trim();
        String channelName = req.getChannel_name().trim();
        long readCount = req.getRead_count();
        long timeMs = req.getTime_ms();
        String clientKeyB64 = req.getClient_key().trim();
        String signatureB64 = req.getSignature().trim();

        if (!authenticatedLogin.equalsIgnoreCase(login)) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                    "LOGIN_MISMATCH", "Состояние чтения принадлежит другому пользователю");
        }
        long nowMs = System.currentTimeMillis();
        if (timeMs > nowMs + MAX_FUTURE_SKEW_MS) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                    "BAD_TIME", "Некорректное время подписи");
        }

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

            String userClientKey = String.valueOf(ctx.getCurrentUser().getClientKey() == null
                    ? "" : ctx.getCurrentUser().getClientKey()).trim();
            if (userClientKey.isBlank() || !userClientKey.equals(clientKeyB64)) {
                return NetExceptionResponseFactory.error(req, 403,
                        "DEVICE_KEY_MISMATCH", "client_key не соответствует пользователю");
            }

            String signText = ShineSignatureConstants.CHANNEL_READ_STATE_PREFIX
                    + escapePart(login) + '|'
                    + escapePart(ownerBch) + '|'
                    + escapePart(channelName) + '|'
                    + timeMs + '|'
                    + readCount;
            if (!Ed25519Util.verify(signText.getBytes(StandardCharsets.UTF_8), sig64, pubKey32)) {
                return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED,
                        "INVALID_SIGNATURE", "Подпись состояния чтения канала не прошла проверку");
            }

            ChannelReadStateDAO dao = ChannelReadStateDAO.getInstance();
            ChannelReadStateDAO.UpsertResult result;
            try (Connection c = DbController.getInstance().getConnection()) {
                if (!dao.hasActiveSubscription(c, authenticatedLogin, ownerBch, channelName,
                        MsgSubType.CONNECTION_FOLLOW)) {
                    return NetExceptionResponseFactory.error(req, 409,
                            "CHANNEL_NOT_FOLLOWED", "Пользователь не подписан на этот канал");
                }
                String ownerLogin = dao.resolveOwnerLogin(c, ownerBch, channelName);
                Integer channelRoot = dao.resolvePublicChannelRootByName(c, ownerBch, channelName);
                if (ownerLogin == null || ownerLogin.isBlank() || channelRoot == null) {
                    return NetExceptionResponseFactory.error(req, 404,
                            "CHANNEL_NOT_FOUND", "Канал не найден");
                }

                // Never persist a watermark beyond the number of messages that really exists.
                // Without this guard, one buggy/malicious oversized read_count would be monotonic
                // and could make all future unread counters impossible to clear correctly.
                long actualMessagesCount = ChannelsReadSupport.countPosts(c, ownerBch, channelRoot);
                long effectiveReadCount = Math.min(readCount, actualMessagesCount);

                result = dao.upsertSignedReadIfNewer(c,
                        authenticatedLogin, ownerLogin, ownerBch, channelName,
                        effectiveReadCount, timeMs, clientKeyB64, signatureB64, nowMs);
            }

            Net_SetChannelReadState_Response resp = new Net_SetChannelReadState_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(authenticatedLogin);
            resp.setOwner_bch_name(ownerBch);
            resp.setChannel_name(channelName);
            resp.setRead_count(result.readCount());
            resp.setUnread_count(result.unreadCount());
            resp.setTime_ms(timeMs);
            resp.setApplied(result.applied());
            if (result.applied()) UserCountersSupport.pushChanged(authenticatedLogin);
            return resp;
        } catch (Exception e) {
            log.error("SetChannelReadState failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR,
                    "INTERNAL_ERROR", NetExceptionResponseFactory.detailedMessage(
                            "Внутренняя ошибка SetChannelReadState", e));
        }
    }

    private static String escapePart(String value) {
        String s = String.valueOf(value == null ? "" : value);
        return s.replace("\\", "\\\\").replace("|", "\\|");
    }
}
