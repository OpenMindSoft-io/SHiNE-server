package shine.db.entities;

/**
 * Candidate-блок будущего fork во время смены ключей.
 *
 * Эти записи намеренно не попадают в обычную таблицу blocks и поэтому
 * не влияют на лайки, ответы, каналы и другие materialized state до
 * финального переключения активного fork.
 */
public final class KeyRotationCandidateBlockEntry {
    private long id;
    private long rotationSessionId;
    private String login;
    private String candidateBlockchainName;
    private int blockNumber;
    private byte[] blockHash;
    private byte[] dataItemId;
    private byte[] blockBytes;
    private boolean arweavePublishPending;
    private Long arweavePublishedAtMs;
    private long createdAtMs;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getRotationSessionId() { return rotationSessionId; }
    public void setRotationSessionId(long rotationSessionId) { this.rotationSessionId = rotationSessionId; }
    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public String getCandidateBlockchainName() { return candidateBlockchainName; }
    public void setCandidateBlockchainName(String candidateBlockchainName) { this.candidateBlockchainName = candidateBlockchainName; }
    public int getBlockNumber() { return blockNumber; }
    public void setBlockNumber(int blockNumber) { this.blockNumber = blockNumber; }
    public byte[] getBlockHash() { return blockHash; }
    public void setBlockHash(byte[] blockHash) { this.blockHash = blockHash; }
    public byte[] getDataItemId() { return dataItemId; }
    public void setDataItemId(byte[] dataItemId) { this.dataItemId = dataItemId; }
    public byte[] getBlockBytes() { return blockBytes; }
    public void setBlockBytes(byte[] blockBytes) { this.blockBytes = blockBytes; }
    public boolean isArweavePublishPending() { return arweavePublishPending; }
    public void setArweavePublishPending(boolean arweavePublishPending) { this.arweavePublishPending = arweavePublishPending; }
    public Long getArweavePublishedAtMs() { return arweavePublishedAtMs; }
    public void setArweavePublishedAtMs(Long arweavePublishedAtMs) { this.arweavePublishedAtMs = arweavePublishedAtMs; }
    public long getCreatedAtMs() { return createdAtMs; }
    public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
}
