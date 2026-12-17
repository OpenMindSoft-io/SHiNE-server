package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_DmSyncBatch_Response extends Net_Response {
    private String ownerLogin;
    private int limit;
    private int rawBytes;
    private boolean hasMore;
    private long nextStoredAtMs;
    private String nextMessageKey;
    private List<Item> items = new ArrayList<>();

    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }
    public int getLimit() { return limit; }
    public void setLimit(int limit) { this.limit = limit; }
    public int getRawBytes() { return rawBytes; }
    public void setRawBytes(int rawBytes) { this.rawBytes = rawBytes; }
    public boolean isHasMore() { return hasMore; }
    public void setHasMore(boolean hasMore) { this.hasMore = hasMore; }
    public long getNextStoredAtMs() { return nextStoredAtMs; }
    public void setNextStoredAtMs(long nextStoredAtMs) { this.nextStoredAtMs = nextStoredAtMs; }
    public String getNextMessageKey() { return nextMessageKey; }
    public void setNextMessageKey(String nextMessageKey) { this.nextMessageKey = nextMessageKey; }
    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }

    public static class Item {
        private String syncId;
        private String primaryMessageKey;
        private long storedAtMs;
        private List<String> blobsB64 = new ArrayList<>();

        public String getSyncId() { return syncId; }
        public void setSyncId(String syncId) { this.syncId = syncId; }
        public String getPrimaryMessageKey() { return primaryMessageKey; }
        public void setPrimaryMessageKey(String primaryMessageKey) { this.primaryMessageKey = primaryMessageKey; }
        public long getStoredAtMs() { return storedAtMs; }
        public void setStoredAtMs(long storedAtMs) { this.storedAtMs = storedAtMs; }
        public List<String> getBlobsB64() { return blobsB64; }
        public void setBlobsB64(List<String> blobsB64) {
            this.blobsB64 = blobsB64 == null ? new ArrayList<>() : blobsB64;
        }
    }
}
