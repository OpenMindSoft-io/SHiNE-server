package server.logic.ws_protocol.JSON.handlers.channels;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import shine.db.DbController;
import shine.db.dao.UserNotificationSeenStateDAO;
import shine.db.dao.ChannelReadStateDAO;
import shine.db.dao.UserNotificationsStateDAO;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * Temporary calculator behind the stable GetUserCounters/UserCountersChanged contract.
 * It intentionally uses current DB state today; later it can read one materialized row/cache
 * without changing API or UI.
 */
public final class UserCountersSupport {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private UserCountersSupport() {}

    public record Snapshot(long dmUnreadCount, long channelsUnreadCount, long repliesUnreadCount,
                           long connectionsUnreadCount, long eventsUnreadCount) {
        public long notificationsUnreadCount() {
            return repliesUnreadCount + connectionsUnreadCount + eventsUnreadCount;
        }
    }

    public static Snapshot calculate(Connection c, String login) throws Exception {
        long dm = countDmUnread(c, login);
        long channels = countChannelsUnread(c, login);
        UserNotificationSeenStateDAO seen = UserNotificationSeenStateDAO.getInstance();
        UserNotificationsStateDAO notifications = UserNotificationsStateDAO.getInstance();
        long repliesSeen = seen.getSeenAt(c, login, "replies");
        long connectionsSeen = seen.getSeenAt(c, login, "connections");
        long eventsSeen = seen.getSeenAt(c, login, "events");
        long replies = notifications.countUnseen(c, login, "reply", repliesSeen);
        long connections = notifications.countUnseen(c, login, "connection", connectionsSeen);
        long events = notifications.countUnseen(c, login, "event", eventsSeen);
        return new Snapshot(dm, channels, replies, connections, events);
    }

    public static Snapshot calculate(String login) throws Exception {
        try (Connection c = DbController.getInstance().getConnection()) {
            return calculate(c, login);
        }
    }

    public static void pushChanged(String login) {
        if (login == null || login.isBlank()) return;
        try {
            Snapshot s = calculate(login);
            ObjectNode payload = toPayload(login, s);
            String eventId = "user-counters-" + System.currentTimeMillis();
            for (ConnectionContext ctx : ActiveConnectionsRegistry.getInstance().getByLogin(login)) {
                WsEventSender.sendEvent(ctx, "UserCountersChanged", eventId, payload);
            }
        } catch (Exception ignored) {
            // Counter push is best-effort. The client can always recover with GetUserCounters.
        }
    }

    public static ObjectNode toPayload(String login, Snapshot s) {
        ObjectNode p = MAPPER.createObjectNode();
        p.put("login", login);
        p.put("dmUnreadCount", s.dmUnreadCount());
        p.put("channelsUnreadCount", s.channelsUnreadCount());
        p.put("notificationsUnreadCount", s.notificationsUnreadCount());
        ObjectNode n = p.putObject("notifications");
        n.put("replies", s.repliesUnreadCount());
        n.put("connections", s.connectionsUnreadCount());
        n.put("events", s.eventsUnreadCount());
        return p;
    }

    private static long countDmUnread(Connection c, String login) throws Exception {
        String sql = "SELECT COALESCE(SUM(unread_count),0) FROM dm_dialog_state WHERE LOWER(owner_login)=LOWER(?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Math.max(0L, rs.getLong(1)) : 0L;
            }
        }
    }

    private static long countChannelsUnread(Connection c, String login) throws Exception {
        return ChannelReadStateDAO.getInstance().sumUnreadCount(c, login);
    }
}
