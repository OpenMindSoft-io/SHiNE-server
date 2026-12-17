package server.logic.ws_protocol.JSON.handlers.tempToTest.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

/**
 * Ответ SearchUsers.
 *
 * Всегда status=200.
 *
 * Пример:
 * {
 *   "op": "SearchUsers",
 *   "requestId": "su-1",
 *   "status": 200,
 *   "payload": {
 *     "logins": ["Anya", "andrew", "Angel"]
 *   }
 * }
 */
public class Net_SearchUsers_Response extends Net_Response {

    private List<String> logins = new ArrayList<>();
    private List<UserItem> users = new ArrayList<>();
    public List<UserItem> getUsers() { return users; }
    public void setUsers(List<UserItem> users) { this.users = users; }

    public static class UserItem {
        private String login, displayName, avatarAr, avatarPr, accountRole;
        public String getAccountRole() { return accountRole; }
        public void setAccountRole(String value) { accountRole = value; }
        public String getLogin() { return login; }
        public void setLogin(String value) { login = value; }
        public String getDisplayName() { return displayName; }
        public void setDisplayName(String value) { displayName = value; }
        public String getAvatarAr() { return avatarAr; }
        public void setAvatarAr(String value) { avatarAr = value; }
        public String getAvatarPr() { return avatarPr; }
        public void setAvatarPr(String value) { avatarPr = value; }
    }


    public List<String> getLogins() { return logins; }
    public void setLogins(List<String> logins) { this.logins = logins; }
}