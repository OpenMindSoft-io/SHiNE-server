package shine.db.entities;

/**
 * Публичное/runtime-состояние одной смены ключей.
 * Приватные ключи и пароли в этой сущности не хранятся никогда.
 */
public final class KeyRotationSessionEntry {
    private long id;
    private String login;
    private KeyRotationStatus status;
    private String sourceBlockchainName;
    private String candidateBlockchainName;
    private String oldRootKey;
    private String oldBlockchainKey;
    private String oldClientKey;
    private String newRootKey;
    private String newBlockchainKey;
    private String newClientKey;
    private int forkFromBlock;
    private byte[] forkFromHash;
    private int sourceTipBlock;
    private byte[] sourceTipHash;
    private short reasonCode;
    private String comment;
    private int progressCurrent;
    private int progressTotal;
    private String pdaRotationSignature;
    private String walletMigrationStatus;
    private String messageMigrationStatus;
    private String lastError;
    private Long lastErrorAtMs;
    private int retryCount;
    private long createdAtMs;
    private long updatedAtMs;
    private Long completedAtMs;
    private Long abortedAtMs;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public KeyRotationStatus getStatus() { return status; }
    public void setStatus(KeyRotationStatus status) { this.status = status; }
    public String getSourceBlockchainName() { return sourceBlockchainName; }
    public void setSourceBlockchainName(String sourceBlockchainName) { this.sourceBlockchainName = sourceBlockchainName; }
    public String getCandidateBlockchainName() { return candidateBlockchainName; }
    public void setCandidateBlockchainName(String candidateBlockchainName) { this.candidateBlockchainName = candidateBlockchainName; }
    public String getOldRootKey() { return oldRootKey; }
    public void setOldRootKey(String oldRootKey) { this.oldRootKey = oldRootKey; }
    public String getOldBlockchainKey() { return oldBlockchainKey; }
    public void setOldBlockchainKey(String oldBlockchainKey) { this.oldBlockchainKey = oldBlockchainKey; }
    public String getOldClientKey() { return oldClientKey; }
    public void setOldClientKey(String oldClientKey) { this.oldClientKey = oldClientKey; }
    public String getNewRootKey() { return newRootKey; }
    public void setNewRootKey(String newRootKey) { this.newRootKey = newRootKey; }
    public String getNewBlockchainKey() { return newBlockchainKey; }
    public void setNewBlockchainKey(String newBlockchainKey) { this.newBlockchainKey = newBlockchainKey; }
    public String getNewClientKey() { return newClientKey; }
    public void setNewClientKey(String newClientKey) { this.newClientKey = newClientKey; }
    public int getForkFromBlock() { return forkFromBlock; }
    public void setForkFromBlock(int forkFromBlock) { this.forkFromBlock = forkFromBlock; }
    public byte[] getForkFromHash() { return forkFromHash; }
    public void setForkFromHash(byte[] forkFromHash) { this.forkFromHash = forkFromHash; }
    public int getSourceTipBlock() { return sourceTipBlock; }
    public void setSourceTipBlock(int sourceTipBlock) { this.sourceTipBlock = sourceTipBlock; }
    public byte[] getSourceTipHash() { return sourceTipHash; }
    public void setSourceTipHash(byte[] sourceTipHash) { this.sourceTipHash = sourceTipHash; }
    public short getReasonCode() { return reasonCode; }
    public void setReasonCode(short reasonCode) { this.reasonCode = reasonCode; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public int getProgressCurrent() { return progressCurrent; }
    public void setProgressCurrent(int progressCurrent) { this.progressCurrent = progressCurrent; }
    public int getProgressTotal() { return progressTotal; }
    public void setProgressTotal(int progressTotal) { this.progressTotal = progressTotal; }
    public String getPdaRotationSignature() { return pdaRotationSignature; }
    public void setPdaRotationSignature(String pdaRotationSignature) { this.pdaRotationSignature = pdaRotationSignature; }
    public String getWalletMigrationStatus() { return walletMigrationStatus; }
    public void setWalletMigrationStatus(String walletMigrationStatus) { this.walletMigrationStatus = walletMigrationStatus; }
    public String getMessageMigrationStatus() { return messageMigrationStatus; }
    public void setMessageMigrationStatus(String messageMigrationStatus) { this.messageMigrationStatus = messageMigrationStatus; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public Long getLastErrorAtMs() { return lastErrorAtMs; }
    public void setLastErrorAtMs(Long lastErrorAtMs) { this.lastErrorAtMs = lastErrorAtMs; }
    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
    public long getCreatedAtMs() { return createdAtMs; }
    public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
    public long getUpdatedAtMs() { return updatedAtMs; }
    public void setUpdatedAtMs(long updatedAtMs) { this.updatedAtMs = updatedAtMs; }
    public Long getCompletedAtMs() { return completedAtMs; }
    public void setCompletedAtMs(Long completedAtMs) { this.completedAtMs = completedAtMs; }
    public Long getAbortedAtMs() { return abortedAtMs; }
    public void setAbortedAtMs(Long abortedAtMs) { this.abortedAtMs = abortedAtMs; }
}
