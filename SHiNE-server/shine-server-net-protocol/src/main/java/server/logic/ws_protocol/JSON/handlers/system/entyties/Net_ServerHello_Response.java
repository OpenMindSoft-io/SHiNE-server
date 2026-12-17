package server.logic.ws_protocol.JSON.handlers.system.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.List;

public final class Net_ServerHello_Response extends Net_Response {
    private boolean accepted;
    private String serverLogin;
    private int protocolVersion;
    private List<String> capabilities;

    public boolean isAccepted() { return accepted; }
    public void setAccepted(boolean accepted) { this.accepted = accepted; }

    public String getServerLogin() { return serverLogin; }
    public void setServerLogin(String serverLogin) { this.serverLogin = serverLogin; }

    public int getProtocolVersion() { return protocolVersion; }
    public void setProtocolVersion(int protocolVersion) { this.protocolVersion = protocolVersion; }

    public List<String> getCapabilities() { return capabilities; }
    public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }
}
