package server.logic.ws_protocol.JSON.messages.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public class Net_SendTestWebPush_Response extends Net_Response {
    private String targetLogin;
    private int attemptedSessions;
    private int sessionsWithPushConfig;
    private int delivered;
    private int failed;
    private long sentAtMs;

    public String getTargetLogin() { return targetLogin; }
    public void setTargetLogin(String targetLogin) { this.targetLogin = targetLogin; }

    public int getAttemptedSessions() { return attemptedSessions; }
    public void setAttemptedSessions(int attemptedSessions) { this.attemptedSessions = attemptedSessions; }

    public int getSessionsWithPushConfig() { return sessionsWithPushConfig; }
    public void setSessionsWithPushConfig(int sessionsWithPushConfig) { this.sessionsWithPushConfig = sessionsWithPushConfig; }

    public int getDelivered() { return delivered; }
    public void setDelivered(int delivered) { this.delivered = delivered; }

    public int getFailed() { return failed; }
    public void setFailed(int failed) { this.failed = failed; }

    public long getSentAtMs() { return sentAtMs; }
    public void setSentAtMs(long sentAtMs) { this.sentAtMs = sentAtMs; }
}
