package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/** Stable UI contract. Server-side calculation may be replaced by materialized counters later. */
public class Net_GetUserCounters_Response extends Net_Response {
    private String login;
    private long dmUnreadCount;
    private long channelsUnreadCount;
    private long notificationsUnreadCount;
    private long notificationRepliesUnreadCount;
    private long notificationConnectionsUnreadCount;
    private long notificationEventsUnreadCount;

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public long getDmUnreadCount() { return dmUnreadCount; }
    public void setDmUnreadCount(long value) { this.dmUnreadCount = value; }
    public long getChannelsUnreadCount() { return channelsUnreadCount; }
    public void setChannelsUnreadCount(long value) { this.channelsUnreadCount = value; }
    public long getNotificationsUnreadCount() { return notificationsUnreadCount; }
    public void setNotificationsUnreadCount(long value) { this.notificationsUnreadCount = value; }
    public long getNotificationRepliesUnreadCount() { return notificationRepliesUnreadCount; }
    public void setNotificationRepliesUnreadCount(long value) { this.notificationRepliesUnreadCount = value; }
    public long getNotificationConnectionsUnreadCount() { return notificationConnectionsUnreadCount; }
    public void setNotificationConnectionsUnreadCount(long value) { this.notificationConnectionsUnreadCount = value; }
    public long getNotificationEventsUnreadCount() { return notificationEventsUnreadCount; }
    public void setNotificationEventsUnreadCount(long value) { this.notificationEventsUnreadCount = value; }
}
