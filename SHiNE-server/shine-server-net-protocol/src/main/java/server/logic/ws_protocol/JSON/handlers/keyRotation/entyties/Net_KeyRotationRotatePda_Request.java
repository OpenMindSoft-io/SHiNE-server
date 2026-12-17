package server.logic.ws_protocol.JSON.handlers.keyRotation.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/**
 * Клиент уже локально подписал и отправил Solana-транзакцию ротации PDA.
 * Серверу передаётся только публичная Solana transaction signature для аудита/возобновления.
 */
public final class Net_KeyRotationRotatePda_Request extends Net_Request {
    private String pdaRotationSignature;

    public String getPdaRotationSignature() { return pdaRotationSignature; }
    public void setPdaRotationSignature(String pdaRotationSignature) { this.pdaRotationSignature = pdaRotationSignature; }
}
