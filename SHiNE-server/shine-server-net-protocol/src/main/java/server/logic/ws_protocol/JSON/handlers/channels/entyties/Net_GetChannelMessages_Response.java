package server.logic.ws_protocol.JSON.handlers.channels.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

import java.util.ArrayList;
import java.util.List;

public class Net_GetChannelMessages_Response extends Net_Response {
    private Channel channel;
    private List<MessageItem> messages = new ArrayList<>();
    private List<ChannelMetaEvent> metaEvents = new ArrayList<>();

    public Channel getChannel() { return channel; }
    public void setChannel(Channel channel) { this.channel = channel; }

    public List<MessageItem> getMessages() { return messages; }
    public void setMessages(List<MessageItem> messages) { this.messages = messages; }

    public List<ChannelMetaEvent> getMetaEvents() { return metaEvents; }
    public void setMetaEvents(List<ChannelMetaEvent> metaEvents) { this.metaEvents = metaEvents; }


    public static class Channel {
        private String ownerLogin;
        private String ownerBlockchainName;
        private String channelName;
        private String displayName;
        private String channelDescription;
        private String avaAr;
        private String avaPr;
        private Long avaSize;
        private Long metaUpdatedAtMs;
        private Long createdAtMs;
        private Integer channelTypeCode;
        private Integer channelTypeVersion;
        private Integer subscribersCount;
        private boolean deleted;
        private long deletedAtMs;
        private Integer deletedBlockNumber;
        private BlockRef channelRoot;

        public String getOwnerLogin() { return ownerLogin; }
        public void setOwnerLogin(String ownerLogin) { this.ownerLogin = ownerLogin; }

        public String getOwnerBlockchainName() { return ownerBlockchainName; }
        public void setOwnerBlockchainName(String ownerBlockchainName) { this.ownerBlockchainName = ownerBlockchainName; }

        public String getChannelName() { return channelName; }
        public void setChannelName(String channelName) { this.channelName = channelName; }

        public String getDisplayName() { return displayName; }
        public void setDisplayName(String displayName) { this.displayName = displayName; }

        public String getChannelDescription() { return channelDescription; }
        public void setChannelDescription(String channelDescription) { this.channelDescription = channelDescription; }

        public String getAvaAr() { return avaAr; }
        public void setAvaAr(String avaAr) { this.avaAr = avaAr; }

        public String getAvaPr() { return avaPr; }
        public void setAvaPr(String avaPr) { this.avaPr = avaPr; }

        public Long getAvaSize() { return avaSize; }
        public void setAvaSize(Long avaSize) { this.avaSize = avaSize; }

        public Long getMetaUpdatedAtMs() { return metaUpdatedAtMs; }
        public void setMetaUpdatedAtMs(Long metaUpdatedAtMs) { this.metaUpdatedAtMs = metaUpdatedAtMs; }

        public Long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(Long createdAtMs) { this.createdAtMs = createdAtMs; }

        public Integer getChannelTypeCode() { return channelTypeCode; }
        public void setChannelTypeCode(Integer channelTypeCode) { this.channelTypeCode = channelTypeCode; }

        public Integer getChannelTypeVersion() { return channelTypeVersion; }
        public void setChannelTypeVersion(Integer channelTypeVersion) { this.channelTypeVersion = channelTypeVersion; }

        public Integer getSubscribersCount() { return subscribersCount; }
        public void setSubscribersCount(Integer subscribersCount) { this.subscribersCount = subscribersCount; }

        public boolean isDeleted() { return deleted; }
        public void setDeleted(boolean deleted) { this.deleted = deleted; }
        public long getDeletedAtMs() { return deletedAtMs; }
        public void setDeletedAtMs(long deletedAtMs) { this.deletedAtMs = deletedAtMs; }
        public Integer getDeletedBlockNumber() { return deletedBlockNumber; }
        public void setDeletedBlockNumber(Integer deletedBlockNumber) { this.deletedBlockNumber = deletedBlockNumber; }

        public BlockRef getChannelRoot() { return channelRoot; }
        public void setChannelRoot(BlockRef channelRoot) { this.channelRoot = channelRoot; }
    }

    public static class ChannelMetaEvent {
        private String kind;
        private BlockRef messageRef;
        private String authorLogin;
        private String authorBlockchainName;
        private Integer lineStep;
        private long createdAtMs;
        private String title;
        private String description;
        private String avaAr;
        private String avaPr;
        private Long avaSize;

        public String getKind() { return kind; }
        public void setKind(String kind) { this.kind = kind; }

        public BlockRef getMessageRef() { return messageRef; }
        public void setMessageRef(BlockRef messageRef) { this.messageRef = messageRef; }

        public String getAuthorLogin() { return authorLogin; }
        public void setAuthorLogin(String authorLogin) { this.authorLogin = authorLogin; }

        public String getAuthorBlockchainName() { return authorBlockchainName; }
        public void setAuthorBlockchainName(String authorBlockchainName) { this.authorBlockchainName = authorBlockchainName; }

        public Integer getLineStep() { return lineStep; }
        public void setLineStep(Integer lineStep) { this.lineStep = lineStep; }

        public long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }

        public String getAvaAr() { return avaAr; }
        public void setAvaAr(String avaAr) { this.avaAr = avaAr; }

        public String getAvaPr() { return avaPr; }
        public void setAvaPr(String avaPr) { this.avaPr = avaPr; }

        public Long getAvaSize() { return avaSize; }
        public void setAvaSize(Long avaSize) { this.avaSize = avaSize; }
    }

    public static class MessageItem {
        private BlockRef messageRef;
        private Integer msgSubType;
        private String authorLogin;
        private String authorBlockchainName;
        private Integer lineStep;
        private String targetBlockchainName;
        private Integer targetBlockNumber;
        private String targetBlockHash;
        private Integer targetMsgSubType;
        private String targetText;
        private String targetAuthorLogin;
        private String targetAuthorBlockchainName;
        private Long targetCreatedAtMs;
        private long createdAtMs;
        private String text;
        private int likesCount;
        private int primaryLikesCount;
        private int shiningLikesCount;
        private boolean likedByMe;
        private int repliesCount;
        private int ratingsCount;
        private String supportStarCents = "0";
        private int versionsTotal;
        private boolean attachmentMetadataValid = true;
        private String arweaveDataItemId;
        private Boolean arweavePublishPending;
        private Long arweavePublishedAtMs;
        private Integer signedDataItemBytes;
        private List<VersionItem> versions = new ArrayList<>();

        public BlockRef getMessageRef() { return messageRef; }
        public void setMessageRef(BlockRef messageRef) { this.messageRef = messageRef; }
        public Integer getMsgSubType() { return msgSubType; }
        public void setMsgSubType(Integer msgSubType) { this.msgSubType = msgSubType; }

        public String getAuthorLogin() { return authorLogin; }
        public void setAuthorLogin(String authorLogin) { this.authorLogin = authorLogin; }

        public String getAuthorBlockchainName() { return authorBlockchainName; }
        public void setAuthorBlockchainName(String authorBlockchainName) { this.authorBlockchainName = authorBlockchainName; }

        public Integer getLineStep() { return lineStep; }
        public void setLineStep(Integer lineStep) { this.lineStep = lineStep; }

        public String getTargetBlockchainName() { return targetBlockchainName; }
        public void setTargetBlockchainName(String targetBlockchainName) { this.targetBlockchainName = targetBlockchainName; }

        public Integer getTargetBlockNumber() { return targetBlockNumber; }
        public void setTargetBlockNumber(Integer targetBlockNumber) { this.targetBlockNumber = targetBlockNumber; }

        public String getTargetBlockHash() { return targetBlockHash; }
        public void setTargetBlockHash(String targetBlockHash) { this.targetBlockHash = targetBlockHash; }

        public Integer getTargetMsgSubType() { return targetMsgSubType; }
        public void setTargetMsgSubType(Integer targetMsgSubType) { this.targetMsgSubType = targetMsgSubType; }

        public String getTargetText() { return targetText; }
        public void setTargetText(String targetText) { this.targetText = targetText; }

        public String getTargetAuthorLogin() { return targetAuthorLogin; }
        public void setTargetAuthorLogin(String targetAuthorLogin) { this.targetAuthorLogin = targetAuthorLogin; }

        public String getTargetAuthorBlockchainName() { return targetAuthorBlockchainName; }
        public void setTargetAuthorBlockchainName(String targetAuthorBlockchainName) { this.targetAuthorBlockchainName = targetAuthorBlockchainName; }

        public Long getTargetCreatedAtMs() { return targetCreatedAtMs; }
        public void setTargetCreatedAtMs(Long targetCreatedAtMs) { this.targetCreatedAtMs = targetCreatedAtMs; }

        public long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }

        public String getText() { return text; }
        public void setText(String text) { this.text = text; }

        public int getLikesCount() { return likesCount; }
        public void setLikesCount(int likesCount) { this.likesCount = likesCount; }
        public int getPrimaryLikesCount() { return primaryLikesCount; }
        public void setPrimaryLikesCount(int primaryLikesCount) { this.primaryLikesCount = primaryLikesCount; }
        public int getShiningLikesCount() { return shiningLikesCount; }
        public void setShiningLikesCount(int shiningLikesCount) { this.shiningLikesCount = shiningLikesCount; }

        public boolean isLikedByMe() { return likedByMe; }
        public void setLikedByMe(boolean likedByMe) { this.likedByMe = likedByMe; }

        public int getRepliesCount() { return repliesCount; }
        public void setRepliesCount(int repliesCount) { this.repliesCount = repliesCount; }

        public int getRatingsCount() { return ratingsCount; }
        public void setRatingsCount(int ratingsCount) { this.ratingsCount = ratingsCount; }
        public String getSupportStarCents() { return supportStarCents; }
        public void setSupportStarCents(String supportStarCents) { this.supportStarCents = supportStarCents == null ? "0" : supportStarCents; }

        public boolean isAttachmentMetadataValid() { return attachmentMetadataValid; }
        public void setAttachmentMetadataValid(boolean value) { this.attachmentMetadataValid = value; }
        public String getArweaveDataItemId() { return arweaveDataItemId; }
        public void setArweaveDataItemId(String value) { this.arweaveDataItemId = value; }
        public Boolean getArweavePublishPending() { return arweavePublishPending; }
        public void setArweavePublishPending(Boolean value) { this.arweavePublishPending = value; }
        public Long getArweavePublishedAtMs() { return arweavePublishedAtMs; }
        public void setArweavePublishedAtMs(Long value) { this.arweavePublishedAtMs = value; }
        public Integer getSignedDataItemBytes() { return signedDataItemBytes; }
        public void setSignedDataItemBytes(Integer value) { this.signedDataItemBytes = value; }

        public int getVersionsTotal() { return versionsTotal; }
        public void setVersionsTotal(int versionsTotal) { this.versionsTotal = versionsTotal; }

        public List<VersionItem> getVersions() { return versions; }
        public void setVersions(List<VersionItem> versions) { this.versions = versions; }
    }

    public static class VersionItem {
        private int versionIndex;
        private int blockNumber;
        private String blockHash;
        private String text;
        private long createdAtMs;
        private boolean attachmentMetadataValid = true;
        private String arweaveDataItemId;
        private Boolean arweavePublishPending;
        private Long arweavePublishedAtMs;
        private Integer signedDataItemBytes;

        public boolean isAttachmentMetadataValid() { return attachmentMetadataValid; }
        public void setAttachmentMetadataValid(boolean value) { this.attachmentMetadataValid = value; }
        public String getArweaveDataItemId() { return arweaveDataItemId; }
        public void setArweaveDataItemId(String value) { this.arweaveDataItemId = value; }
        public Boolean getArweavePublishPending() { return arweavePublishPending; }
        public void setArweavePublishPending(Boolean value) { this.arweavePublishPending = value; }
        public Long getArweavePublishedAtMs() { return arweavePublishedAtMs; }
        public void setArweavePublishedAtMs(Long value) { this.arweavePublishedAtMs = value; }
        public Integer getSignedDataItemBytes() { return signedDataItemBytes; }
        public void setSignedDataItemBytes(Integer value) { this.signedDataItemBytes = value; }

        public int getVersionIndex() { return versionIndex; }
        public void setVersionIndex(int versionIndex) { this.versionIndex = versionIndex; }

        public int getBlockNumber() { return blockNumber; }
        public void setBlockNumber(int blockNumber) { this.blockNumber = blockNumber; }

        public String getBlockHash() { return blockHash; }
        public void setBlockHash(String blockHash) { this.blockHash = blockHash; }

        public String getText() { return text; }
        public void setText(String text) { this.text = text; }

        public long getCreatedAtMs() { return createdAtMs; }
        public void setCreatedAtMs(long createdAtMs) { this.createdAtMs = createdAtMs; }
    }

    public static class BlockRef {
        private int blockNumber;
        private String blockHash;

        public int getBlockNumber() { return blockNumber; }
        public void setBlockNumber(int blockNumber) { this.blockNumber = blockNumber; }

        public String getBlockHash() { return blockHash; }
        public void setBlockHash(String blockHash) { this.blockHash = blockHash; }
    }
}
