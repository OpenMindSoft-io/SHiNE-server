package server.logic.ws_protocol.JSON.handlers.notifications.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_GetNotifications_Request extends Net_Request {
    private Integer limit; // legacy: поле принимается для совместимости, но в v2 не ограничивает выдачу
    private Boolean countsOnly;
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
    public Boolean getCountsOnly() { return countsOnly; }
    public void setCountsOnly(Boolean countsOnly) { this.countsOnly = countsOnly; }
}
