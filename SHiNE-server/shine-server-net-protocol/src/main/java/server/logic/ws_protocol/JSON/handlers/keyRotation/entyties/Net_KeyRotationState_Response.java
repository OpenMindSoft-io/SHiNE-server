package server.logic.ws_protocol.JSON.handlers.keyRotation.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/** Публичное состояние текущей/только что созданной ротации. */
public final class Net_KeyRotationState_Response extends Net_Response {
    private Long rotationSessionId;
    private String rotationStatus;
    private String sourceBlockchainName;
    private String candidateBlockchainName;
    private String oldRootKey;
    private String oldBlockchainKey;
    private String oldClientKey;
    private String newRootKey;
    private String newBlockchainKey;
    private String newClientKey;
    private Integer forkFromBlock;
    private String forkFromHash;
    private Integer sourceTipBlock;
    private String sourceTipHash;
    private Short reasonCode;
    private String comment;
    private Integer progressCurrent;
    private Integer progressTotal;
    private String pdaRotationSignature;
    private String walletMigrationStatus;
    private String messageMigrationStatus;
    private String lastError;
    private Integer retryCount;
    private Long createdAtMs;
    private Long updatedAtMs;

    public Long getRotationSessionId() { return rotationSessionId; }
    public void setRotationSessionId(Long rotationSessionId) { this.rotationSessionId = rotationSessionId; }
    public String getRotationStatus() { return rotationStatus; }
    public void setRotationStatus(String rotationStatus) { this.rotationStatus = rotationStatus; }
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
    public Integer getForkFromBlock() { return forkFromBlock; }
    public void setForkFromBlock(Integer forkFromBlock) { this.forkFromBlock = forkFromBlock; }
    public String getForkFromHash() { return forkFromHash; }
    public void setForkFromHash(String forkFromHash) { this.forkFromHash = forkFromHash; }
    public Integer getSourceTipBlock() { return sourceTipBlock; }
    public void setSourceTipBlock(Integer sourceTipBlock) { this.sourceTipBlock = sourceTipBlock; }
    public String getSourceTipHash() { return sourceTipHash; }
    public void setSourceTipHash(String sourceTipHash) { this.sourceTipHash = sourceTipHash; }
    public Short getReasonCode() { return reasonCode; }
    public void setReasonCode(Short reasonCode) { this.reasonCode = reasonCode; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getProgressCurrent() { return progressCurrent; }
    public void setProgressCurrent(Integer progressCurrent) { this.progressCurrent = progressCurrent; }
    public Integer getProgressTotal() { return progressTotal; }
    public void setProgressTotal(Integer progressTotal) { this.progressTotal = progressTotal; }
    public String getPdaRotationSignature() { return pdaRotationSignature; }
    public void setPdaRotationSignature(String pdaRotationSignature) { this.pdaRotationSignature = pdaRotationSignature; }
    public String getWalletMigrationStatus() { return walletMigrationStatus; }
    public void setWalletMigrationStatus(String walletMigrationStatus) { this.walletMigrationStatus = walletMigrationStatus; }
    public String getMessageMigrationStatus() { return messageMigrationStatus; }
    public void setMessageMigrationStatus(String messageMigrationStatus) { this.messageMigrationStatus = messageMigrationStatus; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public Integer getRetryCount() { return retryCount; }
    public void setRetryCount(Integer retryCount) { this.retryCount = retryCount; }
    public Long getCreatedAtMs() { return createdAtMs; }
    public void setCreatedAtMs(Long createdAtMs) { this.createdAtMs = createdAtMs; }
    public Long getUpdatedAtMs() { return updatedAtMs; }
    public void setUpdatedAtMs(Long updatedAtMs) { this.updatedAtMs = updatedAtMs; }
}
