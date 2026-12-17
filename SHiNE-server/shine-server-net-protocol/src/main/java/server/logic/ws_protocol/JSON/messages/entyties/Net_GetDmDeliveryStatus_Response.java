package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public class Net_GetDmDeliveryStatus_Response extends Net_Response {
    private String messageKey;
    private boolean known;
    private boolean delivered;

    public String getMessageKey() { return messageKey; }
    public void setMessageKey(String value) { this.messageKey = value; }
    public boolean isKnown() { return known; }
    public void setKnown(boolean value) { this.known = value; }
    public boolean isDelivered() { return delivered; }
    public void setDelivered(boolean value) { this.delivered = value; }
}
