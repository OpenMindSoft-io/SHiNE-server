package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_GetDmDeliveryStatus_Request extends Net_Request {
    private String messageKey;

    public String getMessageKey() { return messageKey; }
    public void setMessageKey(String value) { this.messageKey = value; }
}
