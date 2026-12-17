package shine.db.entities;

/**
 * Локальная routing-проекция access server пользователя.
 *
 * Источник:
 *  - user_access_servers_current
 */
public class UserAccessServerRouteEntry {

    private String userLogin;
    private String serverLogin;
    private String serverUrl;
    private String serverClientKey;

    public String getUserLogin() { return userLogin; }
    public void setUserLogin(String userLogin) { this.userLogin = userLogin; }

    public String getServerLogin() { return serverLogin; }
    public void setServerLogin(String serverLogin) { this.serverLogin = serverLogin; }

    public String getServerUrl() { return serverUrl; }
    public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl; }

    public String getServerClientKey() { return serverClientKey; }
    public void setServerClientKey(String serverClientKey) { this.serverClientKey = serverClientKey; }
}
