package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.List;

/** Денежные суммы передаются строками: JS Number не вмещает u64. */
public final class Net_GetSupportHistory_Response extends Net_Response {
    private String login;
    private boolean ready;
    private boolean hasMore;
    private List<Transfer> transfers;
    public String getLogin() { return login; }
    public void setLogin(String v) { login = v; }
    public boolean isReady() { return ready; }
    public void setReady(boolean v) { ready = v; }
    public boolean isHasMore() { return hasMore; }
    public void setHasMore(boolean v) { hasMore = v; }
    public List<Transfer> getTransfers() { return transfers; }
    public void setTransfers(List<Transfer> v) { transfers = v; }
    public record Transfer(String signature, int instructionIndex, long slot, Long blockTime,
            String kind, String senderLogin, String recipientLogin, String amountLamports,
            String amountStarCents, String recipientStarCents, String daoStarCents,
            int targetType, String channelBlockNumber, String channelBlockHash,
            String messageBlockNumber, String messageBlockHash) { }
}
