package server.logic.ws_protocol.JSON.handlers.tempToTest.entyties;

import server.logic.ws_protocol.JSON.entyties.Net_Response;

/**
 * Ответ GetUser.
 *
 * Всегда status=200.
 *
 * Пример (нет пользователя):
 * {
 *   "op": "GetUser",
 *   "requestId": "u-1",
 *   "status": 200,
 *   "payload": { "exists": false }
 * }
 *
 * Пример (есть пользователь):
 * {
 *   "op": "GetUser",
 *   "requestId": "u-1",
 *   "status": 200,
 *   "payload": {
 *     "exists": true,
 *     "login": "Anya",
 *     "blockchainName": "anya-001",
 *     "solanaKey": "...",
 *     "blockchainKey": "...",
 *     "clientKey": "..."
 *   }
 * }
 */
public class Net_GetUser_Response extends Net_Response {

    private Boolean exists;
    private boolean requiresHeaderRecreation;
    public boolean getRequiresHeaderRecreation() { return requiresHeaderRecreation; }
    public void setRequiresHeaderRecreation(boolean value) { requiresHeaderRecreation = value; }

    private String login;
    private String blockchainName;
    private String solanaKey;
    private String blockchainKey;
    private String clientKey;
    private Integer serverLastGlobalNumber;
    private String serverLastGlobalHash;
    private Long serverBlockchainSizeBytes;
    private Long serverBlockchainSizeLimitBytes;
    private Integer ownedPublicChannelsCount;
    private Integer followingUsersCount;
    private Integer followingChannelsCount;
    private Integer closeFriendsCount;
    private Integer friendsCount;
    private Integer primaryConfirmationsReceivedCount;
    private Integer primaryConfirmationsGivenCount;
    private Integer shineConfirmationsReceivedCount;
    private Integer shineConfirmationsGivenCount;

    public Boolean getExists() { return exists; }
    public void setExists(Boolean exists) { this.exists = exists; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public String getBlockchainName() { return blockchainName; }
    public void setBlockchainName(String blockchainName) { this.blockchainName = blockchainName; }

    public String getSolanaKey() { return solanaKey; }
    public void setSolanaKey(String solanaKey) { this.solanaKey = solanaKey; }

    public String getBlockchainKey() { return blockchainKey; }
    public void setBlockchainKey(String blockchainKey) { this.blockchainKey = blockchainKey; }

    public String getClientKey() { return clientKey; }
    public void setClientKey(String clientKey) { this.clientKey = clientKey; }

    public Integer getServerLastGlobalNumber() { return serverLastGlobalNumber; }
    public void setServerLastGlobalNumber(Integer serverLastGlobalNumber) { this.serverLastGlobalNumber = serverLastGlobalNumber; }

    public String getServerLastGlobalHash() { return serverLastGlobalHash; }
    public void setServerLastGlobalHash(String serverLastGlobalHash) { this.serverLastGlobalHash = serverLastGlobalHash; }

    public Long getServerBlockchainSizeBytes() { return serverBlockchainSizeBytes; }
    public void setServerBlockchainSizeBytes(Long serverBlockchainSizeBytes) { this.serverBlockchainSizeBytes = serverBlockchainSizeBytes; }

    public Long getServerBlockchainSizeLimitBytes() { return serverBlockchainSizeLimitBytes; }
    public void setServerBlockchainSizeLimitBytes(Long serverBlockchainSizeLimitBytes) { this.serverBlockchainSizeLimitBytes = serverBlockchainSizeLimitBytes; }

    public Integer getOwnedPublicChannelsCount() { return ownedPublicChannelsCount; }
    public void setOwnedPublicChannelsCount(Integer ownedPublicChannelsCount) { this.ownedPublicChannelsCount = ownedPublicChannelsCount; }

    public Integer getFollowingUsersCount() { return followingUsersCount; }
    public void setFollowingUsersCount(Integer followingUsersCount) { this.followingUsersCount = followingUsersCount; }

    public Integer getFollowingChannelsCount() { return followingChannelsCount; }
    public void setFollowingChannelsCount(Integer followingChannelsCount) { this.followingChannelsCount = followingChannelsCount; }

    public Integer getCloseFriendsCount() { return closeFriendsCount; }
    public void setCloseFriendsCount(Integer closeFriendsCount) { this.closeFriendsCount = closeFriendsCount; }
    public Integer getFriendsCount() { return friendsCount; }
    public void setFriendsCount(Integer friendsCount) { this.friendsCount = friendsCount; }
    public Integer getPrimaryConfirmationsReceivedCount() { return primaryConfirmationsReceivedCount; }
    public void setPrimaryConfirmationsReceivedCount(Integer v) { this.primaryConfirmationsReceivedCount = v; }
    public Integer getPrimaryConfirmationsGivenCount() { return primaryConfirmationsGivenCount; }
    public void setPrimaryConfirmationsGivenCount(Integer v) { this.primaryConfirmationsGivenCount = v; }
    public Integer getShineConfirmationsReceivedCount() { return shineConfirmationsReceivedCount; }
    public void setShineConfirmationsReceivedCount(Integer v) { this.shineConfirmationsReceivedCount = v; }
    public Integer getShineConfirmationsGivenCount() { return shineConfirmationsGivenCount; }
    public void setShineConfirmationsGivenCount(Integer v) { this.shineConfirmationsGivenCount = v; }

}
