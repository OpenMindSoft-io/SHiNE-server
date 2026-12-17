package server.logic.ws_protocol.JSON.handlers.auth.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/**
 * Ответ на SessionLogin (v2).
 * payload: { "storagePwd": "base64(32)" }
 */
public class Net_SessionLogin_Response extends Net_Response {

    private String storagePwd;
    private String connectionScope;

    public String getStoragePwd() {
        return storagePwd;
    }

    public void setStoragePwd(String storagePwd) {
        this.storagePwd = storagePwd;
    }

    public String getConnectionScope() { return connectionScope; }
    public void setConnectionScope(String connectionScope) { this.connectionScope = connectionScope; }
}