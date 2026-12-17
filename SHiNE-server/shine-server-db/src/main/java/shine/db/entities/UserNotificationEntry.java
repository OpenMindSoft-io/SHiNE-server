package shine.db.entities;

public class UserNotificationEntry {
    private String ownerLogin;
    private String notificationKind;
    private long createdAtMs;
    private String sourceLogin;
    private String sourceBchName;
    private int sourceBlockNumber;
    private byte[] sourceBlockHash;
    private String targetLogin;
    private String targetBchName;
    private Integer targetBlockNumber;
    private byte[] targetBlockHash;
    private int sourceMsgSubType;
    private String sourceText;

    public String getOwnerLogin() { return ownerLogin; }
    public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }
    public String getNotificationKind() { return notificationKind; }
    public void setNotificationKind(String notificationKind) { this.notificationKind = notificationKind; }
    public long getCreatedAtMs() { return createdAtMs; }
    public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
    public String getSourceLogin() { return sourceLogin; }
    public void setSourceLogin(String sourceLogin) { this.sourceLogin = sourceLogin; }
    public String getSourceBchName() { return sourceBchName; }
    public void setSourceBchName(String sourceBchName) { this.sourceBchName = sourceBchName; }
    public int getSourceBlockNumber() { return sourceBlockNumber; }
    public void setSourceBlockNumber(int sourceBlockNumber) { this.sourceBlockNumber = sourceBlockNumber; }
    public byte[] getSourceBlockHash() { return sourceBlockHash; }
    public void setSourceBlockHash(byte[] sourceBlockHash) { this.sourceBlockHash = sourceBlockHash; }
    public String getTargetLogin() { return targetLogin; }
    public void setTargetLogin(String targetLogin) { this.targetLogin = targetLogin; }
    public String getTargetBchName() { return targetBchName; }
    public void setTargetBchName(String targetBchName) { this.targetBchName = targetBchName; }
    public Integer getTargetBlockNumber() { return targetBlockNumber; }
    public void setTargetBlockNumber(Integer targetBlockNumber) { this.targetBlockNumber = targetBlockNumber; }
    public byte[] getTargetBlockHash() { return targetBlockHash; }
    public void setTargetBlockHash(byte[] targetBlockHash) { this.targetBlockHash = targetBlockHash; }
    public int getSourceMsgSubType() { return sourceMsgSubType; }
    public void setSourceMsgSubType(int sourceMsgSubType) { this.sourceMsgSubType = sourceMsgSubType; }
    public String getSourceText() { return sourceText; }
    public void setSourceText(String sourceText) { this.sourceText = sourceText; }
}
