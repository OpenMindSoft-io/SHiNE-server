package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_SendSignal_Response extends Net_Response {
    private int deliveredCount;
    private List<String> deliveredSessionIds = new ArrayList<>();
    private int deliveredWsSessions;
    private int deliveredFcmSessions;
    private int deliveredWebPushSessions;

    public int getDeliveredCount() {
        return deliveredCount;
    }

    public void setDeliveredCount(int deliveredCount) {
        this.deliveredCount = deliveredCount;
    }

    public List<String> getDeliveredSessionIds() {
        return deliveredSessionIds;
    }

    public void setDeliveredSessionIds(List<String> deliveredSessionIds) {
        this.deliveredSessionIds = deliveredSessionIds;
    }

    public int getDeliveredWsSessions() {
        return deliveredWsSessions;
    }

    public void setDeliveredWsSessions(int deliveredWsSessions) {
        this.deliveredWsSessions = deliveredWsSessions;
    }

    public int getDeliveredFcmSessions() {
        return deliveredFcmSessions;
    }

    public void setDeliveredFcmSessions(int deliveredFcmSessions) {
        this.deliveredFcmSessions = deliveredFcmSessions;
    }

    public int getDeliveredWebPushSessions() {
        return deliveredWebPushSessions;
    }

    public void setDeliveredWebPushSessions(int deliveredWebPushSessions) {
        this.deliveredWebPushSessions = deliveredWebPushSessions;
    }
}
