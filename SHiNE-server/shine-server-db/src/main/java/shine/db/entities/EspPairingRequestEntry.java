package shine.db.entities;

public class EspPairingRequestEntry {

    private String pairingId;
    private String login;
    private String requesterSessionKey;
    private int requesterSessionType;
    private String requesterClientPlatform;
    private int payloadType;
    private String status;
    private String shortCode;
    private String fingerprintB58;
    private String encryptedPayload;
    private String rejectReason;
    private String approvedBySessionId;
    private long createdAtMs;
    private long expiresAtMs;
    private long updatedAtMs;
    private boolean deliveredToHomeserver;

    public String getPairingId() {
        return pairingId;
    }

    public void setPairingId(String pairingId) {
        this.pairingId = pairingId;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getRequesterSessionKey() {
        return requesterSessionKey;
    }

    public void setRequesterSessionKey(String requesterSessionKey) {
        this.requesterSessionKey = requesterSessionKey;
    }

    public int getRequesterSessionType() {
        return requesterSessionType;
    }

    public void setRequesterSessionType(int requesterSessionType) {
        this.requesterSessionType = requesterSessionType;
    }

    public String getRequesterClientPlatform() {
        return requesterClientPlatform;
    }

    public void setRequesterClientPlatform(String requesterClientPlatform) {
        this.requesterClientPlatform = requesterClientPlatform;
    }

    public int getPayloadType() {
        return payloadType;
    }

    public void setPayloadType(int payloadType) {
        this.payloadType = payloadType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public String getEncryptedPayload() {
        return encryptedPayload;
    }

    public void setEncryptedPayload(String encryptedPayload) {
        this.encryptedPayload = encryptedPayload;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public String getApprovedBySessionId() {
        return approvedBySessionId;
    }

    public void setApprovedBySessionId(String approvedBySessionId) {
        this.approvedBySessionId = approvedBySessionId;
    }

    public long getCreatedAtMs() {
        return createdAtMs;
    }

    public void setCreatedAtMs(long createdAtMs) {
        this.createdAtMs = createdAtMs;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    public void setExpiresAtMs(long expiresAtMs) {
        this.expiresAtMs = expiresAtMs;
    }

    public long getUpdatedAtMs() {
        return updatedAtMs;
    }

    public void setUpdatedAtMs(long updatedAtMs) {
        this.updatedAtMs = updatedAtMs;
    }

    public boolean isDeliveredToHomeserver() {
        return deliveredToHomeserver;
    }

    public void setDeliveredToHomeserver(boolean deliveredToHomeserver) {
        this.deliveredToHomeserver = deliveredToHomeserver;
    }
}
