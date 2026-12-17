package server.logic.ws_protocol.JSON.handlers.keyRotation.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/**
 * Запуск смены ключей. Старые ключи сервер берёт из текущего Solana PDA;
 * клиент передаёт только новые публичные ключи и выбранную точку fork.
 */
public final class Net_KeyRotationStart_Request extends Net_Request {
    private String newRootKey;
    private String newBlockchainKey;
    private String newClientKey;
    private int forkFromBlock;
    private String forkFromHash;
    private short reasonCode;
    private String comment;

    public String getNewRootKey() { return newRootKey; }
    public void setNewRootKey(String newRootKey) { this.newRootKey = newRootKey; }
    public String getNewBlockchainKey() { return newBlockchainKey; }
    public void setNewBlockchainKey(String newBlockchainKey) { this.newBlockchainKey = newBlockchainKey; }
    public String getNewClientKey() { return newClientKey; }
    public void setNewClientKey(String newClientKey) { this.newClientKey = newClientKey; }
    public int getForkFromBlock() { return forkFromBlock; }
    public void setForkFromBlock(int forkFromBlock) { this.forkFromBlock = forkFromBlock; }
    public String getForkFromHash() { return forkFromHash; }
    public void setForkFromHash(String forkFromHash) { this.forkFromHash = forkFromHash; }
    public short getReasonCode() { return reasonCode; }
    public void setReasonCode(short reasonCode) { this.reasonCode = reasonCode; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
