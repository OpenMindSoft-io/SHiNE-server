package shine.db.entities;

import java.util.Arrays;

public class ChannelNameStateEntry {
    private String slug;
    private String displayName;
    private String channelDescription;
    private String ownerLogin;
    private String ownerBlockchainName;
    private int channelTypeCode;
    private int channelTypeVersion;
    private int channelRootBlockNumber;
    private byte[] channelRootBlockHash;
    private long createdAtMs;
    private String avaAr;
    private String avaPr;
    private long avaSize;
    private long metaUpdatedAtMs;

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getChannelDescription() {
        return channelDescription;
    }

    public void setChannelDescription(String channelDescription) {
        this.channelDescription = channelDescription;
    }

    public String getOwnerLogin() {
        return ownerLogin;
    }

    public void setOwnerLogin(String ownerLogin) {
        this.ownerLogin = ownerLogin;
    }

    public String getOwnerBlockchainName() {
        return ownerBlockchainName;
    }

    public void setOwnerBlockchainName(String ownerBlockchainName) {
        this.ownerBlockchainName = ownerBlockchainName;
    }

    public int getChannelTypeCode() {
        return channelTypeCode;
    }

    public void setChannelTypeCode(int channelTypeCode) {
        this.channelTypeCode = channelTypeCode;
    }

    public int getChannelTypeVersion() {
        return channelTypeVersion;
    }

    public void setChannelTypeVersion(int channelTypeVersion) {
        this.channelTypeVersion = channelTypeVersion;
    }

    public int getChannelRootBlockNumber() {
        return channelRootBlockNumber;
    }

    public void setChannelRootBlockNumber(int channelRootBlockNumber) {
        this.channelRootBlockNumber = channelRootBlockNumber;
    }

    public byte[] getChannelRootBlockHash() {
        return channelRootBlockHash == null ? null : Arrays.copyOf(channelRootBlockHash, channelRootBlockHash.length);
    }

    public void setChannelRootBlockHash(byte[] channelRootBlockHash) {
        this.channelRootBlockHash = channelRootBlockHash == null ? null : Arrays.copyOf(channelRootBlockHash, channelRootBlockHash.length);
    }

    public long getCreatedAtMs() {
        return createdAtMs;
    }

    public void setCreatedAtMs(long createdAtMs) {
        this.createdAtMs = createdAtMs;
    }

    public String getAvaAr() {
        return avaAr;
    }

    public void setAvaAr(String avaAr) {
        this.avaAr = avaAr;
    }

    public String getAvaPr() {
        return avaPr;
    }

    public void setAvaPr(String avaPr) {
        this.avaPr = avaPr;
    }

    public long getAvaSize() {
        return avaSize;
    }

    public void setAvaSize(long avaSize) {
        this.avaSize = avaSize;
    }

    public long getMetaUpdatedAtMs() {
        return metaUpdatedAtMs;
    }

    public void setMetaUpdatedAtMs(long metaUpdatedAtMs) {
        this.metaUpdatedAtMs = metaUpdatedAtMs;
    }
}
