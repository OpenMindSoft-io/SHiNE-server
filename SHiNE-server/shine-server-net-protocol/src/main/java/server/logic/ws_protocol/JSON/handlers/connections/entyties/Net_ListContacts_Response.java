package server.logic.ws_protocol.JSON.handlers.connections.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_ListContacts_Response extends Net_Response {
    private String login;
    private List<DialogItem> dialogs = new ArrayList<>();

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public List<DialogItem> getDialogs() { return dialogs; }
    public void setDialogs(List<DialogItem> dialogs) { this.dialogs = dialogs; }

    public static class DialogItem {
        private String peerLogin;
        private String relationFlag;
        private String firstName;
        private String lastName;
        private String avatarAr;
        private Avatar avatar;
        private String accountRole;
        private String shineStatus;
        private String lastMessageBlobB64;
        private long lastMessageTimeMs;
        private int unreadCount;
        private boolean hasDialog;

        public String getPeerLogin() { return peerLogin; }
        public void setPeerLogin(String peerLogin) { this.peerLogin = peerLogin; }
        public String getRelationFlag() { return relationFlag; }
        public void setRelationFlag(String relationFlag) { this.relationFlag = relationFlag; }
        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }
        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }
        public String getAvatarAr() { return avatarAr; }
        public void setAvatarAr(String avatarAr) { this.avatarAr = avatarAr; }
        public Avatar getAvatar() { return avatar; }
        public void setAvatar(Avatar avatar) { this.avatar = avatar; }
        public String getAccountRole() { return accountRole; }
        public void setAccountRole(String accountRole) { this.accountRole = accountRole; }
        public String getShineStatus() { return shineStatus; }
        public void setShineStatus(String shineStatus) { this.shineStatus = shineStatus; }
        public String getLastMessageBlobB64() { return lastMessageBlobB64; }
        public void setLastMessageBlobB64(String lastMessageBlobB64) { this.lastMessageBlobB64 = lastMessageBlobB64; }
        public long getLastMessageTimeMs() { return lastMessageTimeMs; }
        public void setLastMessageTimeMs(long lastMessageTimeMs) { this.lastMessageTimeMs = lastMessageTimeMs; }
        public int getUnreadCount() { return unreadCount; }
        public void setUnreadCount(int unreadCount) { this.unreadCount = unreadCount; }
        public boolean isHasDialog() { return hasDialog; }
        public void setHasDialog(boolean hasDialog) { this.hasDialog = hasDialog; }
    }

    public static class Avatar {
        private String ar;
        private String pr;
        public String getAr() { return ar; }
        public void setAr(String ar) { this.ar = ar; }
        public String getPr() { return pr; }
        public void setPr(String pr) { this.pr = pr; }
    }
}
