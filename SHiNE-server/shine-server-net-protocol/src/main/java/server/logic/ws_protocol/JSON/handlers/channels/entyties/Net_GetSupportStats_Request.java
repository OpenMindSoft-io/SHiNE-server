package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Публичная статистика поддержки Paid-пользователя, логин SHiNE. */
public final class Net_GetSupportStats_Request extends Net_Request {
    private String login;
    public String getLogin() { return login; }
    public void setLogin(String value) { login = value; }
}
