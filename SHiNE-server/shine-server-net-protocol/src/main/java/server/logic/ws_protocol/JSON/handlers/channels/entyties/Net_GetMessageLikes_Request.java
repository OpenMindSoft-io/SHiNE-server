package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_GetMessageLikes_Request extends Net_Request {
    private MessageSelector message;
    private Integer limit;

    public MessageSelector getMessage() { return message; }
    public void setMessage(MessageSelector message) { this.message = message; }

    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }

    public static class MessageSelector {
        private String blockchainName;
        private Integer blockNumber;
        private String blockHash;

        public String getBlockchainName() { return blockchainName; }
        public void setBlockchainName(String blockchainName) { this.blockchainName = blockchainName; }

        public Integer getBlockNumber() { return blockNumber; }
        public void setBlockNumber(Integer blockNumber) { this.blockNumber = blockNumber; }

        public String getBlockHash() { return blockHash; }
        public void setBlockHash(String blockHash) { this.blockHash = blockHash; }
    }
}
