package server.logic.ws_protocol.JSON.handlers.userSettings.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public class Net_UpsertUserSetting_Response extends Net_Response {
    private String login;
    private Integer setting_type;
    private String setting_key;
    private Long time_ms;

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public Integer getSetting_type() { return setting_type; }
    public void setSetting_type(Integer setting_type) { this.setting_type = setting_type; }

    public String getSetting_key() { return setting_key; }
    public void setSetting_key(String setting_key) { this.setting_key = setting_key; }

    public Long getTime_ms() { return time_ms; }
    public void setTime_ms(Long time_ms) { this.time_ms = time_ms; }

}
