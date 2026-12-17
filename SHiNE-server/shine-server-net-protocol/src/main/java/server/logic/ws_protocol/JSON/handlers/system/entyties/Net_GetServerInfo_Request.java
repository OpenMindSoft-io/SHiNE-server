package server.logic.ws_protocol.JSON.handlers.system.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/**
 * GetServerInfo:
 * {
 *   "op": "GetServerInfo",
 *   "requestId": "req-1",
 *   "payload": {}
 * }
 */
public class Net_GetServerInfo_Request extends Net_Request {
    // Совместимость с предыдущим клиентом: язык больше не влияет на описание узла.
    private String language;

    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
}
