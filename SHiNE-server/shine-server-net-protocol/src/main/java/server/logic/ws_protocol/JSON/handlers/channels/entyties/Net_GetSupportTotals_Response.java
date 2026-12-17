package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.List;

public class Net_GetSupportTotals_Response extends Net_Response {
    private String channelReceivedStarCents;
    private List<MessageTotal> messages;
    public String getChannelReceivedStarCents() { return channelReceivedStarCents; }
    public void setChannelReceivedStarCents(String value) { channelReceivedStarCents = value; }
    public List<MessageTotal> getMessages() { return messages; }
    public void setMessages(List<MessageTotal> value) { messages = value; }
    public record MessageTotal(String blockNumber, String blockHash, String receivedStarCents) {}
}
