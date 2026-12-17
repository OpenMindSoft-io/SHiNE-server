package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Агрегаты поддержки только по проверенной корневой ссылке канала. */
public class Net_GetSupportTotals_Request extends Net_Request {
    private String channelRootBlockHash;
    private Long channelRootBlockNumber;
    public String getChannelRootBlockHash() { return channelRootBlockHash; }
    public void setChannelRootBlockHash(String value) { channelRootBlockHash = value; }
    public Long getChannelRootBlockNumber() { return channelRootBlockNumber; }
    public void setChannelRootBlockNumber(Long value) { channelRootBlockNumber = value; }
}
