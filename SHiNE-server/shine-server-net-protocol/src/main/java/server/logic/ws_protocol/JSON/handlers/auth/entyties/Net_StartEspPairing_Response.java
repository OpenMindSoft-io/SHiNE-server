package server.logic.ws_protocol.JSON.handlers.auth.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public class Net_StartEspPairing_Response extends Net_Response {
    private String pairingId;
    private String state;
    private String shortCode;
    private String fingerprintB58;
    private long expiresAtMs;
    private boolean trustedSessionOnline;

    public String getPairingId() {
        return pairingId;
    }

    public void setPairingId(String pairingId) {
        this.pairingId = pairingId;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getShortCode() {
        return shortCode;
    }

    public void setShortCode(String shortCode) {
        this.shortCode = shortCode;
    }

    public String getFingerprintB58() {
        return fingerprintB58;
    }

    public void setFingerprintB58(String fingerprintB58) {
        this.fingerprintB58 = fingerprintB58;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    public void setExpiresAtMs(long expiresAtMs) {
        this.expiresAtMs = expiresAtMs;
    }

    public boolean isTrustedSessionOnline() {
        return trustedSessionOnline;
    }

    public void setTrustedSessionOnline(boolean trustedSessionOnline) {
        this.trustedSessionOnline = trustedSessionOnline;
    }
}
