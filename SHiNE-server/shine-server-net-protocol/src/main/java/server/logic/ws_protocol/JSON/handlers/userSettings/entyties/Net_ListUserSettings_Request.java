package server.logic.ws_protocol.JSON.handlers.userSettings.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_ListUserSettings_Request extends Net_Request {
    private String login;
    private String settings_hash;
    public String getSettings_hash() { return settings_hash; }
    public void setSettings_hash(String value) { settings_hash = value; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
}
