package server.logic.ws_protocol.JSON.handlers.blockchain.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.ArrayList;
import java.util.List;

public final class Net_GetMyBlockchain_Response extends Net_Response {
    private String login;
    private String blockchainName;
    private int tipBlockNumber;
    private String tipBlockHash;
    private Integer nextBeforeBlock;
    private List<BlockItem> blocks = new ArrayList<>();

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public String getBlockchainName() { return blockchainName; }
    public void setBlockchainName(String blockchainName) { this.blockchainName = blockchainName; }
    public int getTipBlockNumber() { return tipBlockNumber; }
    public void setTipBlockNumber(int tipBlockNumber) { this.tipBlockNumber = tipBlockNumber; }
    public String getTipBlockHash() { return tipBlockHash; }
    public void setTipBlockHash(String tipBlockHash) { this.tipBlockHash = tipBlockHash; }
    public Integer getNextBeforeBlock() { return nextBeforeBlock; }
    public void setNextBeforeBlock(Integer nextBeforeBlock) { this.nextBeforeBlock = nextBeforeBlock; }
    public List<BlockItem> getBlocks() { return blocks; }
    public void setBlocks(List<BlockItem> blocks) { this.blocks = blocks; }

    public static final class BlockItem {
        private int blockNumber;
        private String blockHash;
        private String prevBlockHash;
        private long timestampMs;
        private int msgType;
        private int msgSubType;
        private int msgVersion;
        private String toLogin;
        private Integer toForkNumber;
        private Integer toBlockNumber;
        private String toBlockHash;
        private String blockBytesB64;
        private Integer thisLineNumber;

        public int getBlockNumber() { return blockNumber; }
        public void setBlockNumber(int blockNumber) { this.blockNumber = blockNumber; }
        public String getBlockHash() { return blockHash; }
        public void setBlockHash(String blockHash) { this.blockHash = blockHash; }
        public String getPrevBlockHash() { return prevBlockHash; }
        public void setPrevBlockHash(String prevBlockHash) { this.prevBlockHash = prevBlockHash; }
        public long getTimestampMs() { return timestampMs; }
        public void setTimestampMs(long timestampMs) { this.timestampMs = timestampMs; }
        public int getMsgType() { return msgType; }
        public void setMsgType(int msgType) { this.msgType = msgType; }
        public int getMsgSubType() { return msgSubType; }
        public void setMsgSubType(int msgSubType) { this.msgSubType = msgSubType; }
        public int getMsgVersion() { return msgVersion; }
        public void setMsgVersion(int msgVersion) { this.msgVersion = msgVersion; }
        public String getToLogin() { return toLogin; }
        public void setToLogin(String toLogin) { this.toLogin = toLogin; }
        public Integer getToForkNumber() { return toForkNumber; }
        public void setToForkNumber(Integer toForkNumber) { this.toForkNumber = toForkNumber; }
        public Integer getToBlockNumber() { return toBlockNumber; }
        public void setToBlockNumber(Integer toBlockNumber) { this.toBlockNumber = toBlockNumber; }
        public String getToBlockHash() { return toBlockHash; }
        public void setToBlockHash(String toBlockHash) { this.toBlockHash = toBlockHash; }
        public Integer getThisLineNumber() { return thisLineNumber; }
        public void setThisLineNumber(Integer value) { thisLineNumber = value; }
        public String getBlockBytesB64() { return blockBytesB64; }
        public void setBlockBytesB64(String blockBytesB64) { this.blockBytesB64 = blockBytesB64; }
    }
}
