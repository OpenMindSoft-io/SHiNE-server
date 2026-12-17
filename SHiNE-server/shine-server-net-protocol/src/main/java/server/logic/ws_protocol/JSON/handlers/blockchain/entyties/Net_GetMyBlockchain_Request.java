package server.logic.ws_protocol.JSON.handlers.blockchain.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Paginated read of the authenticated user's current materialized blockchain. */
public final class Net_GetMyBlockchain_Request extends Net_Request {
    /** Inclusive highest block number to return. Null/<0 means current tip. */
    private Integer beforeBlock;
    /** 1..100, default 50. */
    private Integer limit;
    /** Include complete serialized ANS-104 DataItem for rotation/UI inspection. */
    private Boolean includeBlockBytes;

    public Integer getBeforeBlock() { return beforeBlock; }
    public void setBeforeBlock(Integer beforeBlock) { this.beforeBlock = beforeBlock; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
    public Boolean getIncludeBlockBytes() { return includeBlockBytes; }
    public void setIncludeBlockBytes(Boolean includeBlockBytes) { this.includeBlockBytes = includeBlockBytes; }
}
