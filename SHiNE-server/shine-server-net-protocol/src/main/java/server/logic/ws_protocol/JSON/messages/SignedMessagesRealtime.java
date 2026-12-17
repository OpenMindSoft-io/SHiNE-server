package server.logic.ws_protocol.JSON.messages;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.push.WebPushSender;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import shine.db.dao.ActiveSessionsDAO;
import shine.db.dao.DmDialogStateDAO;
import shine.db.dao.SignedMessagesDAO;
import shine.db.entities.ActiveSessionEntry;
import shine.db.entities.SignedMessageEntry;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public final class SignedMessagesRealtime {
    private static final Logger log = LoggerFactory.getLogger(SignedMessagesRealtime.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ScheduledExecutorService BACKLOG_EXECUTOR = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread thread = new Thread(r, "signed-messages-backlog");
            thread.setDaemon(true);
            return thread;
        }
    });

    private SignedMessagesRealtime() {}

    static DeliveryCounters deliverToRelevantSessions(SignedMessageEntry message, SignedMessageBlock block) throws Exception {
        return deliverToRelevantSessions(message, block, null);
    }

    static DeliveryCounters deliverToRelevantSessions(
            SignedMessageEntry message,
            SignedMessageBlock block,
            String excludeSessionId
    ) throws Exception {
        DeliveryCounters counters = new DeliveryCounters();
        long now = System.currentTimeMillis();
        for (String targetLogin : targetLoginsForMessage(message)) {
            boolean incomingNotification = shouldPushNewIncomingMessage(targetLogin, message, block);
            DmDialogStateDAO.NotificationState notificationState = incomingNotification
                    ? loadNotificationState(targetLogin, message.getFromLogin()) : null;
            List<ActiveSessionEntry> sessions = ActiveSessionsDAO.getInstance().getByLogin(targetLogin);
            List<String> sessionIdsToTrack = new ArrayList<>();
            for (ActiveSessionEntry s : sessions) {
                String sessionId = s.getSessionId();
                if (excludeSessionId != null && excludeSessionId.equals(sessionId)) {
                    continue;
                }
                sessionIdsToTrack.add(sessionId);
            }
            SignedMessagesDAO.getInstance().ensureDeliveryRows(message.getMessageKey(), sessionIdsToTrack, now);
            for (ActiveSessionEntry s : sessions) {
                String sessionId = s.getSessionId();
                if (excludeSessionId != null && excludeSessionId.equals(sessionId)) {
                    continue;
                }
                boolean deliveredOnline = sendEventToSessionIfOnline(sessionId, targetLogin, message, false, notificationState);
                if (deliveredOnline) {
                    counters.wsDelivered++;
                    continue;
                }
                if (incomingNotification) {
                    boolean pushed = pushNewMessageNotification(s, message, notificationState);
                    if (pushed) counters.pushDelivered++;
                }
            }
        }
        return counters;
    }

    public static void dispatchPendingForSession(ConnectionContext ctx) {
        if (ctx == null || !ctx.isAuthenticatedUser()) return;
        String login = ctx.getLogin();
        String sessionId = ctx.getSessionId();
        if (isBlank(login) || isBlank(sessionId)) return;
        dispatchPendingForSession(login, sessionId);
    }

    public static void dispatchPendingForSessionAsync(ConnectionContext ctx, long delayMs) {
        if (ctx == null || !ctx.isAuthenticatedUser()) return;
        String login = safeLower(ctx.getLogin());
        String sessionId = String.valueOf(ctx.getSessionId() == null ? "" : ctx.getSessionId()).trim();
        if (isBlank(login) || isBlank(sessionId)) return;
        long safeDelayMs = Math.max(0L, delayMs);
        BACKLOG_EXECUTOR.schedule(() -> dispatchPendingForSession(login, sessionId), safeDelayMs, TimeUnit.MILLISECONDS);
    }

    private static void dispatchPendingForSession(String login, String sessionId) {
        try {
            List<SignedMessageEntry> pending = SignedMessagesDAO.getInstance()
                    .listPendingForSession(login, sessionId);
            for (SignedMessageEntry e : pending) {
                sendEventToSessionIfOnline(sessionId, login, e, true, null);
            }
        } catch (Exception e) {
            log.warn("Failed to dispatch pending messages for sessionId={}", sessionId, e);
        }
    }

    private static boolean sendEventToSessionIfOnline(
            String sessionId,
            String actualTargetLogin,
            SignedMessageEntry message,
            boolean backlog,
            DmDialogStateDAO.NotificationState notificationState
    ) {
        ConnectionContext targetCtx = ActiveConnectionsRegistry.getInstance().getBySessionId(sessionId);
        if (targetCtx == null) return false;

        String blobB64 = Base64.getEncoder().encodeToString(message.getRawBlock());
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("messageKey", message.getMessageKey());
        payload.put("baseKey", message.getBaseKey());
        payload.put("fromLogin", message.getFromLogin());
        payload.put("toLogin", message.getToLogin());
        payload.put("targetLogin", actualTargetLogin);
        payload.put("messageType", message.getMessageType());
        payload.put("timeMs", message.getTimeMs());
        payload.put("nonce", message.getNonce());
        payload.put("blobB64", blobB64);
        payload.put("backlog", backlog);
        if (message.getMessageType() == SignedMessageBlock.TYPE_INCOMING_TEXT && notificationState != null) {
            payload.put("unreadCount", notificationState.unreadCount());
            payload.put("notificationVersionMs", notificationState.versionMs());
        }
        if (message.getReceiptRefBaseKey() != null) {
            payload.put("receiptRefBaseKey", message.getReceiptRefBaseKey());
        }
        return WsEventSender.sendEvent(targetCtx, "SignedMessageArrived", message.getMessageKey(), payload);
    }

    private static boolean shouldPushNewIncomingMessage(String targetLogin, SignedMessageEntry message, SignedMessageBlock block) {
        if (block == null) return false;
        if (message.getMessageType() != SignedMessageBlock.TYPE_INCOMING_TEXT) return false;
        if (!targetLogin.equalsIgnoreCase(message.getToLogin())) return false;
        return block.revisionTimeMs == 0;
    }

    private static DmDialogStateDAO.NotificationState loadNotificationState(String ownerLogin, String peerLogin) {
        try {
            return DmDialogStateDAO.getInstance().getNotificationState(ownerLogin, peerLogin);
        } catch (Exception e) {
            log.warn("Не удалось получить счётчик непрочитанных DM для {} / {}", ownerLogin, peerLogin, e);
            return null;
        }
    }

    private static boolean pushNewMessageNotification(
            ActiveSessionEntry session, SignedMessageEntry message, DmDialogStateDAO.NotificationState notificationState
    ) {
        try {
            if (session == null) return false;
            if (isBlank(session.getPushEndpoint()) || isBlank(session.getPushP256dhKey()) || isBlank(session.getPushAuthKey())) {
                return false;
            }
            ObjectNode payload = MAPPER.createObjectNode();
            payload.put("kind", "new_message");
            payload.put("toLogin", session.getLogin());
            payload.put("fromLogin", message.getFromLogin());
            payload.put("messageKey", message.getMessageKey());
            payload.put("text", "Новое сообщение от " + message.getFromLogin());
            if (notificationState != null) {
                payload.put("unreadCount", notificationState.unreadCount());
                payload.put("notificationVersionMs", notificationState.versionMs());
            }
            return WebPushSender.sendBase64Payload(
                    session.getPushEndpoint(),
                    session.getPushP256dhKey(),
                    session.getPushAuthKey(),
                    payload.toString()
            );
        } catch (Exception e) {
            log.warn("Не удалось подготовить Web Push для DM {}", message.getMessageKey(), e);
            return false;
        }
    }

    private static List<String> targetLoginsForMessage(SignedMessageEntry message) {
        Set<String> out = new LinkedHashSet<>();
        int type = message.getMessageType();
        if (type == SignedMessageBlock.TYPE_INCOMING_TEXT || type == SignedMessageBlock.TYPE_READ_INCOMING) {
            out.add(safeLower(message.getToLogin()));
        } else if (type == SignedMessageBlock.TYPE_OUTGOING_COPY || type == SignedMessageBlock.TYPE_READ_OUTGOING_COPY) {
            out.add(safeLower(message.getFromLogin()));
        } else if (type >= SignedMessageBlock.TYPE_MESSAGE_DELETED_BY_SENDER
                && type <= SignedMessageBlock.TYPE_CONVERSATION_DELETED_BY_RECIPIENT) {
            out.add(safeLower(message.getFromLogin()));
            out.add(safeLower(message.getToLogin()));
        } else if (!isBlank(message.getTargetLogin())) {
            out.add(safeLower(message.getTargetLogin()));
        }
        out.remove("");
        return new ArrayList<>(out);
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    static final class DeliveryCounters {
        int wsDelivered;
        int pushDelivered;
    }
}
