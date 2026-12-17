package server.logic.ws_protocol.JSON.handlers.system.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Request;

import java.util.List;

public final class Net_ServerHello_Request extends Net_Request {
    private String serverLogin;
    private Integer protocolVersion;
    private List<String> capabilities;

    public String getServerLogin() { return serverLogin; }
    public void setServerLogin(String serverLogin) { this.serverLogin = serverLogin; }

    public Integer getProtocolVersion() { return protocolVersion; }
    public void setProtocolVersion(Integer protocolVersion) { this.protocolVersion = protocolVersion; }

    public List<String> getCapabilities() { return capabilities; }
    public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }
}
