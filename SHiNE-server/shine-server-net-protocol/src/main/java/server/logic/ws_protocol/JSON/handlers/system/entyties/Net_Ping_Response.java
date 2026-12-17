package server.logic.ws_protocol.JSON.handlers.system.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/**
 * Pong-ответ:
 * {
 *   "op": "Ping",
 *   "requestId": "req-1",
 *   "status": 200,
 *   "payload": {
 *     "ts": 1700000000123,
 *     "uiBuildHash": "20260422164933",
 *     "serverVersion": "1.2.2"
 *   }
 * }
 */
public class Net_Ping_Response extends Net_Response {

    private long ts;
    private String uiBuildHash;
    private String serverVersion;

    public long getTs() { return ts; }
    public void setTs(long ts) { this.ts = ts; }

    public String getUiBuildHash() { return uiBuildHash; }
    public void setUiBuildHash(String uiBuildHash) { this.uiBuildHash = uiBuildHash; }

    public String getServerVersion() { return serverVersion; }
    public void setServerVersion(String serverVersion) { this.serverVersion = serverVersion; }
}
