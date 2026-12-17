package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

public class Net_SetChannelReadState_Response extends Net_Response {
    private String login;
    private String owner_bch_name;
    private String channel_name;
    private Long read_count;
    private Long unread_count;
    private Long time_ms;
    private Boolean applied;

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public String getOwner_bch_name() { return owner_bch_name; }
    public void setOwner_bch_name(String owner_bch_name) { this.owner_bch_name = owner_bch_name; }

    public String getChannel_name() { return channel_name; }
    public void setChannel_name(String channel_name) { this.channel_name = channel_name; }

    public Long getRead_count() { return read_count; }
    public void setRead_count(Long read_count) { this.read_count = read_count; }

    public Long getUnread_count() { return unread_count; }
    public void setUnread_count(Long unread_count) { this.unread_count = unread_count; }

    public Long getTime_ms() { return time_ms; }
    public void setTime_ms(Long time_ms) { this.time_ms = time_ms; }

    public Boolean getApplied() { return applied; }
    public void setApplied(Boolean applied) { this.applied = applied; }
}
