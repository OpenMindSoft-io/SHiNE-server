package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/** Суммы передаются строками в сотых долях Stars: JS Number теряет точность u64. */
public final class Net_GetSupportStats_Response extends Net_Response {
    private String login;
    private boolean available;
    private boolean ready;
    private String supportSentStarCents;
    private String supportReceivedStarCents;
    private String daoDirectStarCents;

    public String getLogin() { return login; }
    public void setLogin(String value) { login = value; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean value) { available = value; }
    public boolean isReady() { return ready; }
    public void setReady(boolean value) { ready = value; }
    public String getSupportSentStarCents() { return supportSentStarCents; }
    public void setSupportSentStarCents(String value) { supportSentStarCents = value; }
    public String getSupportReceivedStarCents() { return supportReceivedStarCents; }
    public void setSupportReceivedStarCents(String value) { supportReceivedStarCents = value; }
    public String getDaoDirectStarCents() { return daoDirectStarCents; }
    public void setDaoDirectStarCents(String value) { daoDirectStarCents = value; }
}
