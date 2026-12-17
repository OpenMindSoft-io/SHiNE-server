package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

public class Net_SendSignal_Request extends Net_Request {
    private String toLogin;
    private String targetMode;
    private String targetSessionId;
    private String signalType;
    private String signalRequestId;
    private String data;
    private Long timeMs;
    private String sessionSignatureB64;
    private String clientSignatureB64;

    public String getToLogin() {
        return toLogin;
    }

    public void setToLogin(String toLogin) {
        this.toLogin = toLogin;
    }

    public String getTargetMode() {
        return targetMode;
    }

    public void setTargetMode(String targetMode) {
        this.targetMode = targetMode;
    }

    public String getTargetSessionId() {
        return targetSessionId;
    }

    public void setTargetSessionId(String targetSessionId) {
        this.targetSessionId = targetSessionId;
    }

    public String getSignalType() {
        return signalType;
    }

    public void setSignalType(String signalType) {
        this.signalType = signalType;
    }

    public String getSignalRequestId() {
        return signalRequestId;
    }

    public void setSignalRequestId(String signalRequestId) {
        this.signalRequestId = signalRequestId;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public Long getTimeMs() {
        return timeMs;
    }

    public void setTimeMs(Long timeMs) {
        this.timeMs = timeMs;
    }

    public String getSessionSignatureB64() {
        return sessionSignatureB64;
    }

    public void setSessionSignatureB64(String sessionSignatureB64) {
        this.sessionSignatureB64 = sessionSignatureB64;
    }

    public String getClientSignatureB64() {
        return clientSignatureB64;
    }

    public void setClientSignatureB64(String clientSignatureB64) {
        this.clientSignatureB64 = clientSignatureB64;
    }
}
