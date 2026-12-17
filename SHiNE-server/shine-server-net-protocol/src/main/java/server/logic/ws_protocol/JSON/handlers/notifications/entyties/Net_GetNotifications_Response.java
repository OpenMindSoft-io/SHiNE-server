package server.logic.ws_protocol.JSON.handlers.notifications.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_GetNotifications_Response extends Net_Response {
    private String login;
    private List<NotificationItem> replies = new ArrayList<>();
    private List<NotificationItem> connections = new ArrayList<>();
    private List<NotificationItem> events = new ArrayList<>();
    private long repliesSeenAtMs, connectionsSeenAtMs, eventsSeenAtMs;
    private long repliesUnseenCount, connectionsUnseenCount, eventsUnseenCount;

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public List<NotificationItem> getReplies() { return replies; }
    public void setReplies(List<NotificationItem> replies) { this.replies = replies; }
    public List<NotificationItem> getConnections() { return connections; }
    public void setConnections(List<NotificationItem> v) { connections = v; }
    public long getRepliesSeenAtMs(){return repliesSeenAtMs;} public void setRepliesSeenAtMs(long v){repliesSeenAtMs=v;}
    public long getConnectionsSeenAtMs(){return connectionsSeenAtMs;} public void setConnectionsSeenAtMs(long v){connectionsSeenAtMs=v;}
    public long getEventsSeenAtMs(){return eventsSeenAtMs;} public void setEventsSeenAtMs(long v){eventsSeenAtMs=v;}
    public long getRepliesUnseenCount(){return repliesUnseenCount;} public void setRepliesUnseenCount(long v){repliesUnseenCount=v;}
    public long getConnectionsUnseenCount(){return connectionsUnseenCount;} public void setConnectionsUnseenCount(long v){connectionsUnseenCount=v;}
    public long getEventsUnseenCount(){return eventsUnseenCount;} public void setEventsUnseenCount(long v){eventsUnseenCount=v;}
    public List<NotificationItem> getEvents() { return events; }
    public void setEvents(List<NotificationItem> events) { this.events = events; }

    public static class NotificationItem {
        private String kind;
        private long createdAtMs;
        private String sourceLogin;
        private String sourceBlockchainName;
        private int sourceBlockNumber;
        private String sourceBlockHash;
        private Integer sourceMsgSubType;
        private Integer connectionTypeCode;
        private String sourceText;
        private String targetLogin;
        private String targetBlockchainName;
        private Integer targetBlockNumber;
        private String targetBlockHash;

        public String getKind() { return kind; }
        public void setKind(String kind) { this.kind = kind; }
        public long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
        public String getSourceLogin() { return sourceLogin; }
        public void setSourceLogin(String sourceLogin) { this.sourceLogin = sourceLogin; }
        public String getSourceBlockchainName() { return sourceBlockchainName; }
        public void setSourceBlockchainName(String sourceBlockchainName) { this.sourceBlockchainName = sourceBlockchainName; }
        public int getSourceBlockNumber() { return sourceBlockNumber; }
        public void setSourceBlockNumber(int sourceBlockNumber) { this.sourceBlockNumber = sourceBlockNumber; }
        public String getSourceBlockHash() { return sourceBlockHash; }
        public void setSourceBlockHash(String sourceBlockHash) { this.sourceBlockHash = sourceBlockHash; }
        public Integer getSourceMsgSubType() { return sourceMsgSubType; }
        public void setSourceMsgSubType(Integer sourceMsgSubType) { this.sourceMsgSubType = sourceMsgSubType; }
        public Integer getConnectionTypeCode() { return connectionTypeCode; }
        public void setConnectionTypeCode(Integer connectionTypeCode) { this.connectionTypeCode = connectionTypeCode; }
        public String getSourceText() { return sourceText; }
        public void setSourceText(String sourceText) { this.sourceText = sourceText; }
        public String getTargetLogin() { return targetLogin; }
        public void setTargetLogin(String targetLogin) { this.targetLogin = targetLogin; }
        public String getTargetBlockchainName() { return targetBlockchainName; }
        public void setTargetBlockchainName(String targetBlockchainName) { this.targetBlockchainName = targetBlockchainName; }
        public Integer getTargetBlockNumber() { return targetBlockNumber; }
        public void setTargetBlockNumber(Integer targetBlockNumber) { this.targetBlockNumber = targetBlockNumber; }
        public String getTargetBlockHash() { return targetBlockHash; }
        public void setTargetBlockHash(String targetBlockHash) { this.targetBlockHash = targetBlockHash; }
    }
}
