package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Поиск публичных каналов по названию, slug и логину владельца. */
public class Net_SearchChannels_Request extends Net_Request {
    private String query;
    private String ownerLogin;
    private Integer limit;

    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
