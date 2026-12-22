package server.logic.ws_protocol.JSON.handlers.userSettings.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_ListUserSettings_Response extends Net_Response {
    private String login;
    private String settings_hash;
    public String getSettings_hash() { return settings_hash; }
    public void setSettings_hash(String value) { settings_hash = value; }
    private List<Item> settings = new ArrayList<>();

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public List<Item> getSettings() { return settings; }
    public void setSettings(List<Item> settings) { this.settings = settings; }

    public static class Item {
        private String login;
        private Integer setting_type;
        private String setting_key;
        private Long time_ms;
        private String value_text;
        private Long value_num;
        private String client_key;
        private String signature;

        public String getLogin() { return login; }
        public void setLogin(String login) { this.login = login; }
        public Integer getSetting_type() { return setting_type; }
        public void setSetting_type(Integer setting_type) { this.setting_type = setting_type; }
        public String getSetting_key() { return setting_key; }
        public void setSetting_key(String setting_key) { this.setting_key = setting_key; }
        public Long getTime_ms() { return time_ms; }
        public void setTime_ms(Long time_ms) { this.time_ms = time_ms; }
        public String getValue_text() { return value_text; }
        public void setValue_text(String value_text) { this.value_text = value_text; }
        public Long getValue_num() { return value_num; }
        public void setValue_num(Long value_num) { this.value_num = value_num; }
        public String getClient_key() { return client_key; }
        public void setClient_key(String client_key) { this.client_key = client_key; }
        public String getSignature() { return signature; }
        public void setSignature(String signature) { this.signature = signature; }
    }
}
