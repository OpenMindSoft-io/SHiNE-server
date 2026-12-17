package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Публичная история подтверждённых пожертвований; пагинация ограничена сервером. */
public final class Net_GetSupportHistory_Request extends Net_Request {
    private String login;
    private Integer limit;
    private Integer offset;
    public String getLogin() { return login; }
    public void setLogin(String v) { login = v; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer v) { limit = v; }
    public Integer getOffset() { return offset; }
    public void setOffset(Integer v) { offset = v; }
}
