package server.logic.ws_protocol.JSON.handlers.system.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_ListBlockchainHeads_Response extends Net_Response {

    public static final class Item {
        private String blockchainName;
        private int lastBlockNumber;
        private String lastBlockHash;
        private long fileSizeBytes;

        public String getBlockchainName() { return blockchainName; }
        public void setBlockchainName(String blockchainName) { this.blockchainName = blockchainName; }

        public int getLastBlockNumber() { return lastBlockNumber; }
        public void setLastBlockNumber(int lastBlockNumber) { this.lastBlockNumber = lastBlockNumber; }

        public String getLastBlockHash() { return lastBlockHash; }
        public void setLastBlockHash(String lastBlockHash) { this.lastBlockHash = lastBlockHash; }

        public long getFileSizeBytes() { return fileSizeBytes; }
        public void setFileSizeBytes(long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }
    }

    private List<Item> blockchains = new ArrayList<>();

    public List<Item> getBlockchains() { return blockchains; }
    public void setBlockchains(List<Item> blockchains) { this.blockchains = blockchains; }
}
