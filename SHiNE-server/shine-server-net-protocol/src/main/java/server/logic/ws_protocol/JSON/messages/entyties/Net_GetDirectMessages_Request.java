package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_GetDirectMessages_Request extends Net_Request {
    private String peerLogin;
    private Integer limit;
    private Long beforeTimeMs;
    private String beforeMessageKey;
    private Long reencryptedBeforeMs;

    public String getPeerLogin() { return peerLogin; }
    public void setPeerLogin(String peerLogin) { this.peerLogin = peerLogin; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
    public Long getBeforeTimeMs() { return beforeTimeMs; }
    public void setBeforeTimeMs(Long beforeTimeMs) { this.beforeTimeMs = beforeTimeMs; }
    public String getBeforeMessageKey() { return beforeMessageKey; }
    public void setBeforeMessageKey(String beforeMessageKey) { this.beforeMessageKey = beforeMessageKey; }
    public Long getReencryptedBeforeMs() { return reencryptedBeforeMs; }
    public void setReencryptedBeforeMs(Long reencryptedBeforeMs) { this.reencryptedBeforeMs = reencryptedBeforeMs; }
}
