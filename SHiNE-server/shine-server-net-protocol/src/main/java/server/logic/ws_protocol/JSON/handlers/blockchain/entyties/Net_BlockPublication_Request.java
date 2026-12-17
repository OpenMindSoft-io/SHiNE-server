package server.logic.ws_protocol.JSON.handlers.blockchain.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public final class Net_BlockPublication_Request extends Net_Request {
    private String blockchainName;
    private String action;
    private int blockNumber;
    private String coreId;
    private String contentId;
    private String coreHash;
    private String contentHash;
    private String error;
    public String getBlockchainName() { return blockchainName; }
    public void setBlockchainName(String v) { blockchainName = v; }
    public String getAction() { return action; }
    public void setAction(String v) { action = v; }
    public int getBlockNumber() { return blockNumber; }
    public void setBlockNumber(int v) { blockNumber = v; }
    public String getCoreId() { return coreId; }
    public void setCoreId(String v) { coreId = v; }
    public String getContentId() { return contentId; }
    public void setContentId(String v) { contentId = v; }
    public String getCoreHash() { return coreHash; }
    public void setCoreHash(String v) { coreHash = v; }
    public String getContentHash() { return contentHash; }
    public void setContentHash(String v) { contentHash = v; }
    public String getError() { return error; }
    public void setError(String v) { error = v; }
}
