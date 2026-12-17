package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_GetDirectMessages_Response extends Net_Response {
    private String login;
    private String peerLogin;
    private int limit;
    private boolean hasMore;
    private Long nextBeforeTimeMs;
    private String nextBeforeMessageKey;
    private PeerCard peer;
    private List<MessageItem> messages = new ArrayList<>();

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public String getPeerLogin() { return peerLogin; }
    public void setPeerLogin(String peerLogin) { this.peerLogin = peerLogin; }
    public int getLimit() { return limit; }
    public void setLimit(int limit) { this.limit = limit; }
    public boolean isHasMore() { return hasMore; }
    public void setHasMore(boolean hasMore) { this.hasMore = hasMore; }
    public Long getNextBeforeTimeMs() { return nextBeforeTimeMs; }
    public void setNextBeforeTimeMs(Long nextBeforeTimeMs) { this.nextBeforeTimeMs = nextBeforeTimeMs; }
    public String getNextBeforeMessageKey() { return nextBeforeMessageKey; }
    public void setNextBeforeMessageKey(String nextBeforeMessageKey) { this.nextBeforeMessageKey = nextBeforeMessageKey; }
    public PeerCard getPeer() { return peer; }
    public void setPeer(PeerCard peer) { this.peer = peer; }
    public List<MessageItem> getMessages() { return messages; }
    public void setMessages(List<MessageItem> messages) { this.messages = messages; }


    public static class PeerCard {
        private String login;
        private String firstName;
        private String lastName;
        private Avatar avatar;
        private String relationType;
        private String accountRole;
        private String shineStatus;

        public String getLogin() { return login; }
        public void setLogin(String login) { this.login = login; }
        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }
        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }
        public Avatar getAvatar() { return avatar; }
        public void setAvatar(Avatar avatar) { this.avatar = avatar; }
        public String getRelationType() { return relationType; }
        public void setRelationType(String relationType) { this.relationType = relationType; }
        public String getAccountRole() { return accountRole; }
        public void setAccountRole(String accountRole) { this.accountRole = accountRole; }
        public String getShineStatus() { return shineStatus; }
        public void setShineStatus(String shineStatus) { this.shineStatus = shineStatus; }
    }

    public static class Avatar {
        private String ar;
        private String pr;
        public String getAr() { return ar; }
        public void setAr(String ar) { this.ar = ar; }
        public String getPr() { return pr; }
        public void setPr(String pr) { this.pr = pr; }
    }

    public static class MessageItem {
        private String messageKey;
        private String baseKey;
        private String fromLogin;
        private String toLogin;
        private int messageType;
        private long timeMs;
        private long nonce;
        private long revisionTimeMs;
        private long reencryptedAtMs;
        private long createdAtMs;
        private Long readAtMs;
        private String blobB64;
        private String deliveryState;

        public String getMessageKey() { return messageKey; }
        public void setMessageKey(String messageKey) { this.messageKey = messageKey; }
        public String getBaseKey() { return baseKey; }
        public void setBaseKey(String baseKey) { this.baseKey = baseKey; }
        public String getFromLogin() { return fromLogin; }
        public void setFromLogin(String fromLogin) { this.fromLogin = fromLogin; }
        public String getToLogin() { return toLogin; }
        public void setToLogin(String toLogin) { this.toLogin = toLogin; }
        public int getMessageType() { return messageType; }
        public void setMessageType(int messageType) { this.messageType = messageType; }
        public long getTimeMs() { return timeMs; }
        public void setTimeMs(long timeMs) { this.timeMs = timeMs; }
        public long getNonce() { return nonce; }
        public void setNonce(long nonce) { this.nonce = nonce; }
        public long getRevisionTimeMs() { return revisionTimeMs; }
        public void setRevisionTimeMs(long revisionTimeMs) { this.revisionTimeMs = revisionTimeMs; }
        public long getReencryptedAtMs() { return reencryptedAtMs; }
        public void setReencryptedAtMs(long reencryptedAtMs) { this.reencryptedAtMs = reencryptedAtMs; }
        public long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
        public Long getReadAtMs() { return readAtMs; }
        public void setReadAtMs(Long readAtMs) { this.readAtMs = readAtMs; }
        public String getBlobB64() { return blobB64; }
        public void setBlobB64(String blobB64) { this.blobB64 = blobB64; }
        public String getDeliveryState() { return deliveryState; }
        public void setDeliveryState(String deliveryState) { this.deliveryState = deliveryState; }
    }
}
