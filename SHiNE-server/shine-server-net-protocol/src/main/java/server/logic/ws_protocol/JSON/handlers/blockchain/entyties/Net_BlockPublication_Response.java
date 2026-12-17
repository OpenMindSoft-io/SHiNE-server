package server.logic.ws_protocol.JSON.handlers.blockchain.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.List;
import java.util.Map;

public final class Net_BlockPublication_Response extends Net_Response {
    private List<Map<String,Object>> pendingBlocks = List.of();
    private String publicationStatus;
    public List<Map<String,Object>> getPendingBlocks() { return pendingBlocks; }
    public void setPendingBlocks(List<Map<String,Object>> v) { pendingBlocks = v; }
    public String getPublicationStatus() { return publicationStatus; }
    public void setPublicationStatus(String v) { publicationStatus = v; }
}
