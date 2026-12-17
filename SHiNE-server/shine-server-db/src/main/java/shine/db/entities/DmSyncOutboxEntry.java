package shine.db.entities;

public class DmSyncOutboxEntry {
    private String ownerLogin;
    private String primaryMessageKey;
    private String eventId;
    private String secondaryMessageKey;
    private boolean synced;
    private long createdAtMs;
    private long updatedAtMs;

    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String value) { this.ownerLogin = value; }
    public String getPrimaryMessageKey() { return primaryMessageKey; }
    public void setPrimaryMessageKey(String value) { this.primaryMessageKey = value; }
    public String getEventId() { return eventId; }
    public void setEventId(String value) { this.eventId = value; }
    public String getSecondaryMessageKey() { return secondaryMessageKey; }
    public void setSecondaryMessageKey(String value) { this.secondaryMessageKey = value; }
    public boolean isSynced() { return synced; }
    public void setSynced(boolean value) { this.synced = value; }
    public long getCreatedAtMs() { return createdAtMs; }
    public void setCreatedAtMs(long value) { this.createdAtMs = value; }
    public long getUpdatedAtMs() { return updatedAtMs; }
    public void setUpdatedAtMs(long value) { this.updatedAtMs = value; }
}
