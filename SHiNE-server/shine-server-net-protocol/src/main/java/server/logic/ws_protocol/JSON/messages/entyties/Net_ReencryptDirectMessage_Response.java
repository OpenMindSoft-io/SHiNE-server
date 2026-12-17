package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public final class Net_ReencryptDirectMessage_Response extends Net_Response {
    private String messageKey;
    private long reencryptedAtMs;
    public String getMessageKey() { return messageKey; }
    public void setMessageKey(String messageKey) { this.messageKey = messageKey; }
    public long getReencryptedAtMs() { return reencryptedAtMs; }
    public void setReencryptedAtMs(long reencryptedAtMs) { this.reencryptedAtMs = reencryptedAtMs; }
}
