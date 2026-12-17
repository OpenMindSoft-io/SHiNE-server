package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.ArrayList;
import java.util.List;

public class Net_GetMessageLikes_Response extends Net_Response {
    private List<UserItem> shining = new ArrayList<>();
    private List<UserItem> official = new ArrayList<>();
    private List<UserItem> others = new ArrayList<>();
    private int total;
    private boolean truncated;

    public List<UserItem> getShining() { return shining; }
    public void setShining(List<UserItem> shining) { this.shining = shining; }
    public List<UserItem> getOfficial() { return official; }
    public void setOfficial(List<UserItem> official) { this.official = official; }
    public List<UserItem> getOthers() { return others; }
    public void setOthers(List<UserItem> others) { this.others = others; }
    public int getTotal() { return total; }
    public void setTotal(int total) { this.total = total; }
    public boolean isTruncated() { return truncated; }
    public void setTruncated(boolean truncated) { this.truncated = truncated; }

    public static class UserItem {
        private String login;
        private String firstName;
        private String lastName;
        private String avatarAr;
        private String avatarPr;

        public String getLogin() { return login; }
        public void setLogin(String login) { this.login = login; }
        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }
        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }
        public String getAvatarAr() { return avatarAr; }
        public void setAvatarAr(String avatarAr) { this.avatarAr = avatarAr; }
        public String getAvatarPr() { return avatarPr; }
        public void setAvatarPr(String avatarPr) { this.avatarPr = avatarPr; }
    }
}
