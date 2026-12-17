package shine.db.entities;

public class DmSyncPeerStateEntry {
    private String ownerLogin;
    private String remoteServerLogin;
    private String remoteServerUrl;
    private long cursorStoredAtMs;
    private String cursorMessageKey;
    private boolean bootstrapCompleted;
    private Long lastSyncAtMs;
    private String lastError;
    private long updatedAtMs;

    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }
    public String getRemoteServerLogin() { return remoteServerLogin; }
    public void setRemoteServerLogin(String remoteServerLogin) { this.remoteServerLogin = remoteServerLogin; }
    public String getRemoteServerUrl() { return remoteServerUrl; }
    public void setRemoteServerUrl(String remoteServerUrl) { this.remoteServerUrl = remoteServerUrl; }
    public long getCursorStoredAtMs() { return cursorStoredAtMs; }
    public void setCursorStoredAtMs(long cursorStoredAtMs) { this.cursorStoredAtMs = cursorStoredAtMs; }
    public String getCursorMessageKey() { return cursorMessageKey; }
    public void setCursorMessageKey(String cursorMessageKey) { this.cursorMessageKey = cursorMessageKey; }
    public boolean isBootstrapCompleted() { return bootstrapCompleted; }
    public void setBootstrapCompleted(boolean bootstrapCompleted) { this.bootstrapCompleted = bootstrapCompleted; }
    public Long getLastSyncAtMs() { return lastSyncAtMs; }
    public void setLastSyncAtMs(Long lastSyncAtMs) { this.lastSyncAtMs = lastSyncAtMs; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public long getUpdatedAtMs() { return updatedAtMs; }
    public void setUpdatedAtMs(long updatedAtMs) { this.updatedAtMs = updatedAtMs; }
}
