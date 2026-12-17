package server.logic.ws_protocol.JSON.handlers.keyRotation.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** Продолжить post-PDA этап после фактической клиентской работы. */
public final class Net_KeyRotationContinue_Request extends Net_Request {
    private String walletMigrationStatus;

    public String getWalletMigrationStatus() { return walletMigrationStatus; }
    public void setWalletMigrationStatus(String walletMigrationStatus) { this.walletMigrationStatus = walletMigrationStatus; }
}
