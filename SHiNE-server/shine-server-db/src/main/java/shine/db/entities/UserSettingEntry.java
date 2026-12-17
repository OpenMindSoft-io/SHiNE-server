package shine.db.entities;

/** Одна локально сохранённая подписанная пользовательская настройка. */
public class UserSettingEntry {
    private String login;
    private int settingType;
    private String settingKey;
    private long timeMs;
    private String valueText;
    private long valueNum;
    private String clientKey;
    private String signature;

    public UserSettingEntry() {}

    public UserSettingEntry(
            String login,
            int settingType,
            String settingKey,
            long timeMs,
            String valueText,
            long valueNum,
            String clientKey,
            String signature
    ) {
        this.login = login;
        this.settingType = settingType;
        this.settingKey = settingKey;
        this.timeMs = timeMs;
        this.valueText = valueText;
        this.valueNum = valueNum;
        this.clientKey = clientKey;
        this.signature = signature;
    }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public int getSettingType() { return settingType; }
    public void setSettingType(int settingType) { this.settingType = settingType; }
    public String getSettingKey() { return settingKey; }
    public void setSettingKey(String settingKey) { this.settingKey = settingKey; }
    public long getTimeMs() { return timeMs; }
    public void setTimeMs(long timeMs) { this.timeMs = timeMs; }
    public String getValueText() { return valueText; }
    public void setValueText(String valueText) { this.valueText = valueText; }
    public long getValueNum() { return valueNum; }
    public void setValueNum(long valueNum) { this.valueNum = valueNum; }
    public String getClientKey() { return clientKey; }
    public void setClientKey(String clientKey) { this.clientKey = clientKey; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
}
