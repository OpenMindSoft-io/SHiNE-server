package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.ArrayList;
import java.util.List;

public class Net_SearchChannels_Response extends Net_Response {
    private List<ChannelItem> channels = new ArrayList<>();
    public List<ChannelItem> getChannels() { return channels; }
    public void setChannels(List<ChannelItem> channels) { this.channels = channels; }

    public static class ChannelItem {
        private String ownerLogin, slug, displayName, description, avatarAr, avatarPr,
                ownerBlockchainName, rootBlockHashHex;
        private int rootBlockNumber, subscribersCount;
        public String getOwnerLogin() { return ownerLogin; }
        public void setOwnerLogin(String v) { ownerLogin = v; }
        public String getSlug() { return slug; }
        public void setSlug(String v) { slug = v; }
        public String getDisplayName() { return displayName; }
        public void setDisplayName(String v) { displayName = v; }
        public String getDescription() { return description; }
        public void setDescription(String v) { description = v; }
        public String getAvatarAr() { return avatarAr; }
        public void setAvatarAr(String v) { avatarAr = v; }
        public String getAvatarPr() { return avatarPr; }
        public void setAvatarPr(String v) { avatarPr = v; }
        public String getOwnerBlockchainName() { return ownerBlockchainName; }
        public void setOwnerBlockchainName(String v) { ownerBlockchainName = v; }
        public int getRootBlockNumber() { return rootBlockNumber; }
        public void setRootBlockNumber(int v) { rootBlockNumber = v; }
        public String getRootBlockHashHex() { return rootBlockHashHex; }
        public void setRootBlockHashHex(String v) { rootBlockHashHex = v; }
        public int getSubscribersCount() { return subscribersCount; }
        public void setSubscribersCount(int v) { subscribersCount = v; }
    }
}
