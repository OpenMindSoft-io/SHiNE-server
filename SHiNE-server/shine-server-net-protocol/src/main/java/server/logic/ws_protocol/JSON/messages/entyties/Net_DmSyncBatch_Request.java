package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

import java.util.ArrayList;
import java.util.List;

public class Net_DmSyncBatch_Request extends Net_Request {
    private String ownerLogin;
    private Long afterStoredAtMs;
    private String afterMessageKey;
    private Integer limit;
    private Integer maxBytes;
    private List<String> ackSyncIds = new ArrayList<>();

    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }
    public Long getAfterStoredAtMs() { return afterStoredAtMs; }
    public void setAfterStoredAtMs(Long afterStoredAtMs) { this.afterStoredAtMs = afterStoredAtMs; }
    public String getAfterMessageKey() { return afterMessageKey; }
    public void setAfterMessageKey(String afterMessageKey) { this.afterMessageKey = afterMessageKey; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
    public Integer getMaxBytes() { return maxBytes; }
    public void setMaxBytes(Integer maxBytes) { this.maxBytes = maxBytes; }
    public List<String> getAckSyncIds() { return ackSyncIds; }
    public void setAckSyncIds(List<String> ackSyncIds) {
        this.ackSyncIds = ackSyncIds == null ? new ArrayList<>() : ackSyncIds;
    }
}
