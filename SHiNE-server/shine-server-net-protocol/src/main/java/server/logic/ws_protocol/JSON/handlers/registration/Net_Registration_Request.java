package server.logic.ws_protocol.JSON.handlers.registration;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

/** JSON payload; публичные данные пользователя, пароли/приватные ключи не принимаются. */
public final class Net_Registration_Request extends Net_Request {
    private String fullLogin;
    private String email;
    private String rootPublicKeyB64;
    private String blockchainPublicKeyB64;
    private String clientPublicKeyB64;
    private String challengeId;
    private String code;
    public String getFullLogin() { return fullLogin; }
    public void setFullLogin(String v) { fullLogin = v; }
    public String getEmail() { return email; }
    public void setEmail(String v) { email = v; }
    public String getRootPublicKeyB64() { return rootPublicKeyB64; }
    public void setRootPublicKeyB64(String v) { rootPublicKeyB64 = v; }
    public String getBlockchainPublicKeyB64() { return blockchainPublicKeyB64; }
    public void setBlockchainPublicKeyB64(String v) { blockchainPublicKeyB64 = v; }
    public String getClientPublicKeyB64() { return clientPublicKeyB64; }
    public void setClientPublicKeyB64(String v) { clientPublicKeyB64 = v; }
    public String getChallengeId() { return challengeId; }
    public void setChallengeId(String v) { challengeId = v; }
    public String getCode() { return code; }
    public void setCode(String v) { code = v; }
}
