package server.logic.ws_protocol.JSON.handlers.auth.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/**
 * Ответ ResolveLoginForAuth.
 *
 * resolution:
 *  - LOCAL            пользователь существует и относится к этому серверу;
 *  - REMOTE           пользователь существует, но его первый access server другой;
 *  - NOT_FOUND        пользователя нет в текущем Solana PDA snapshot;
 *  - NO_ACCESS_SERVER пользователь существует, но корректный access server не найден.
 */
public class Net_ResolveLoginForAuth_Response extends Net_Response {
    private String resolution;
    private String login;
    private String accessServerLogin;
    private String accessServerUrl;

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public String getAccessServerLogin() { return accessServerLogin; }
    public void setAccessServerLogin(String accessServerLogin) { this.accessServerLogin = accessServerLogin; }

    public String getAccessServerUrl() { return accessServerUrl; }
    public void setAccessServerUrl(String accessServerUrl) { this.accessServerUrl = accessServerUrl; }
}
