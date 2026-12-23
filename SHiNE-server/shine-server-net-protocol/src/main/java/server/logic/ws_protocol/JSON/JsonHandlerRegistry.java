package server.logic.ws_protocol.JSON;

import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;

import server.logic.ws_protocol.JSON.handlers.auth.Net_AuthChallenge_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_ResolveLoginForAuth_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_CloseActiveSession_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_CloseOtherSessions_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_CreateAuthSession__Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_ListSessions_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_ListEspPairingRequests_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_ApproveEspPairing_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_CancelEspPairing_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_GetEspPairingStatus_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_GetTrustedDeviceLoginSettings_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_RejectEspPairing_Handler;

// --- NEW v2 session login ---
import server.logic.ws_protocol.JSON.handlers.auth.Net_SessionChallenge_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_SessionLogin_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_StartEspPairing_Handler;
import server.logic.ws_protocol.JSON.handlers.auth.Net_UpsertEspPairingSettings_Handler;

// --- auth entities ---
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_AuthChallenge_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ResolveLoginForAuth_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CloseActiveSession_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CloseOtherSessions_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CreateAuthSession_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ListSessions_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ListEspPairingRequests_Request;

// --- NEW v2 entities ---
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_ApproveEspPairing_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_CancelEspPairing_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_GetEspPairingStatus_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_GetTrustedDeviceLoginSettings_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_RejectEspPairing_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_SessionChallenge_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_SessionLogin_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_StartEspPairing_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_UpsertEspPairingSettings_Request;

import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_BlockPublication_Handler;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_BlockPublication_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_GetBlockchainBlock_Handler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_GetMyBlockchain_Handler;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_AddBlock_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetBlockchainBlock_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetMyBlockchain_Request;

import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationStart_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationAddBlock_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationFinishChain_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationRotatePda_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationStatus_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationAbort_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.Net_KeyRotationContinue_Handler;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationStart_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationAddBlock_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationFinishChain_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationRotatePda_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationStatus_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationAbort_Request;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationContinue_Request;

import server.logic.ws_protocol.JSON.handlers.tempToTest.Net_GetUser_Handler;
import server.logic.ws_protocol.JSON.handlers.tempToTest.entyties.Net_GetUser_Request;

// --- NEW: SearchUsers ---
import server.logic.ws_protocol.JSON.handlers.tempToTest.Net_SearchUsers_Handler;
import server.logic.ws_protocol.JSON.handlers.tempToTest.entyties.Net_SearchUsers_Request;

import server.logic.ws_protocol.JSON.handlers.userParams.Net_GetUserParam_Handler;
import server.logic.ws_protocol.JSON.handlers.userParams.Net_ListUserParams_Handler;
import server.logic.ws_protocol.JSON.handlers.userParams.Net_UpsertUserParam_Handler;
import server.logic.ws_protocol.JSON.handlers.userParams.entyties.Net_GetUserParam_Request;
import server.logic.ws_protocol.JSON.handlers.userParams.entyties.Net_ListUserParams_Request;
import server.logic.ws_protocol.JSON.handlers.userParams.entyties.Net_UpsertUserParam_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.Net_GetUserSetting_Handler;
import server.logic.ws_protocol.JSON.handlers.userSettings.Net_ListUserSettings_Handler;
import server.logic.ws_protocol.JSON.handlers.userSettings.Net_UpsertUserSetting_Handler;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_GetUserSetting_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_ListUserSettings_Request;
import server.logic.ws_protocol.JSON.handlers.userSettings.entyties.Net_UpsertUserSetting_Request;

// --- NEW: connections friends lists ---
import server.logic.ws_protocol.JSON.handlers.connections.Net_GetFriendsLists_Handler;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_GetFriendsLists_Request;
import server.logic.ws_protocol.JSON.handlers.channels.ChannelNamesStateBootstrapper;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetChannelMessages_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetMessageThread_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetMessageLikes_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetSupportTotals_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetSupportStats_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetSupportHistory_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetPersonalDiary_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetGroupDialog_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetChannelsCounters_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_ListGroupChats200_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_ListSubscriptionsFeed_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_SearchChannels_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_GetUserCounters_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.Net_SetChannelReadState_Handler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelsCounters_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetGroupDialog_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageThread_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageLikes_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportTotals_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportStats_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportHistory_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetPersonalDiary_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_ListGroupChats200_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_ListSubscriptionsFeed_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SearchChannels_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetUserCounters_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SetChannelReadState_Request;
import server.logic.ws_protocol.JSON.handlers.connections.Net_GetUserConnectionsGraph_Handler;
import server.logic.ws_protocol.JSON.handlers.profile.Net_ListUserProfileRelations_Handler;
import server.logic.ws_protocol.JSON.handlers.profile.Net_ListUserProfileChannels_Handler;
import server.logic.ws_protocol.JSON.handlers.profile.entyties.Net_ListUserProfileRelations_Request;
import server.logic.ws_protocol.JSON.handlers.profile.entyties.Net_ListUserProfileChannels_Request;
import server.logic.ws_protocol.JSON.handlers.connections.Net_AddCloseFriend_Handler;
import server.logic.ws_protocol.JSON.handlers.connections.Net_ListContacts_Handler;
import server.logic.ws_protocol.JSON.handlers.notifications.Net_GetNotifications_Handler;
import server.logic.ws_protocol.JSON.handlers.notifications.Net_SetNotificationState_Handler;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_GetUserConnectionsGraph_Request;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_AddCloseFriend_Request;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_ListContacts_Request;
import server.logic.ws_protocol.JSON.handlers.notifications.entyties.Net_GetNotifications_Request;
import server.logic.ws_protocol.JSON.handlers.notifications.entyties.Net_SetNotificationState_Request;
import server.logic.ws_protocol.JSON.messages.Net_AckSessionDelivery_Handler;
import server.logic.ws_protocol.JSON.messages.Net_CallInviteBroadcast_Handler;
import server.logic.ws_protocol.JSON.messages.Net_CallSignalToSession_Handler;
import server.logic.ws_protocol.JSON.messages.Net_DeleteConversation_Handler;
import server.logic.ws_protocol.JSON.messages.Net_DeleteMessage_Handler;
import server.logic.ws_protocol.JSON.messages.Net_GetDirectMessages_Handler;
import server.logic.ws_protocol.JSON.messages.Net_ReencryptDirectMessage_Handler;
import server.logic.ws_protocol.JSON.messages.Net_SendSignal_Handler;
import server.logic.ws_protocol.JSON.messages.Net_ReceiveIncomingMessage_Handler;
import server.logic.ws_protocol.JSON.messages.Net_SendMessagePair_Handler;
import server.logic.ws_protocol.JSON.messages.Net_SendTestWebPush_Handler;
import server.logic.ws_protocol.JSON.messages.Net_UpsertPushToken_Handler;
import server.logic.ws_protocol.JSON.messages.entyties.Net_AckSessionDelivery_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_CallInviteBroadcast_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_CallSignalToSession_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DeleteConversation_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_DeleteMessage_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_GetDirectMessages_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReencryptDirectMessage_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendSignal_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_ReceiveIncomingMessage_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendMessagePair_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_SendTestWebPush_Request;
import server.logic.ws_protocol.JSON.messages.entyties.Net_UpsertPushToken_Request;

// --- NEW: Ping ---
import server.logic.ws_protocol.JSON.handlers.system.Net_GetServerInfo_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_GetCallIceConfig_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_ClientErrorLog_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_ClientDebugLog_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_ListBlockchainHeads_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_CallDeliveryReport_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_Ping_Handler;
import server.logic.ws_protocol.JSON.handlers.system.Net_ServerHello_Handler;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_CallDeliveryReport_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ClientErrorLog_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ClientDebugLog_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_GetCallIceConfig_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_GetServerInfo_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ListBlockchainHeads_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_Ping_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ServerHello_Request;

import server.logic.ws_protocol.JSON.handlers.registration.Net_Registration_Handler;
import server.logic.ws_protocol.JSON.handlers.registration.Net_Registration_Request;
import java.util.Map;

/**
 * JsonHandlerRegistry — единое место, где руками регистрируются
 * JSON-операции: op → handler и op → requestClass.
 */
public final class JsonHandlerRegistry {

    static {
        ChannelNamesStateBootstrapper.bootstrapOrFailFast();
    }

    private static final Map<String, JsonMessageHandler> HANDLERS = Map.ofEntries(
            Map.entry("GetUser",            new Net_GetUser_Handler()),
            Map.entry("SearchUsers",        new Net_SearchUsers_Handler()),
            Map.entry("SearchChannels",     new Net_SearchChannels_Handler()),

            // --- Registration: 6 согласованных публичных операций ---
            Map.entry("GetNamespaces", new Net_Registration_Handler("GetNamespaces")),
            Map.entry("CheckRegistrationLogin", new Net_Registration_Handler("CheckRegistrationLogin")),
            Map.entry("CheckRegistrationEmail", new Net_Registration_Handler("CheckRegistrationEmail")),
            Map.entry("StartFreeRegistration", new Net_Registration_Handler("StartFreeRegistration")),
            Map.entry("ConfirmFreeRegistration", new Net_Registration_Handler("ConfirmFreeRegistration")),
            Map.entry("GetRegistrationStatus", new Net_Registration_Handler("GetRegistrationStatus")),

            // --- auth ---
            Map.entry("ResolveLoginForAuth", new Net_ResolveLoginForAuth_Handler()),
            Map.entry("AuthChallenge",      new Net_AuthChallenge_Handler()),
            Map.entry("CreateAuthSession",  new Net_CreateAuthSession__Handler()),
            Map.entry("CloseActiveSession", new Net_CloseActiveSession_Handler()),
            Map.entry("CloseOtherSessions", new Net_CloseOtherSessions_Handler()),
            Map.entry("ListSessions",       new Net_ListSessions_Handler()),

            // --- login to existing session in 2 steps ---
            Map.entry("SessionChallenge",   new Net_SessionChallenge_Handler()),
            Map.entry("SessionLogin",       new Net_SessionLogin_Handler()),
            Map.entry("UpsertEspPairingSettings", new Net_UpsertEspPairingSettings_Handler()),
            Map.entry("StartEspPairing", new Net_StartEspPairing_Handler()),
            Map.entry("ListEspPairingRequests", new Net_ListEspPairingRequests_Handler()),
            Map.entry("ApproveEspPairing", new Net_ApproveEspPairing_Handler()),
            Map.entry("RejectEspPairing", new Net_RejectEspPairing_Handler()),
            Map.entry("CancelEspPairing", new Net_CancelEspPairing_Handler()),
            Map.entry("GetEspPairingStatus", new Net_GetEspPairingStatus_Handler()),
            Map.entry("GetTrustedDeviceLoginSettings", new Net_GetTrustedDeviceLoginSettings_Handler()),
            Map.entry("UpsertTrustedDeviceLoginSettings", new Net_UpsertEspPairingSettings_Handler()),
            Map.entry("StartTrustedDeviceLogin", new Net_StartEspPairing_Handler()),
            Map.entry("ListTrustedDeviceLoginRequests", new Net_ListEspPairingRequests_Handler()),
            Map.entry("ApproveTrustedDeviceLogin", new Net_ApproveEspPairing_Handler()),
            Map.entry("RejectTrustedDeviceLogin", new Net_RejectEspPairing_Handler()),
            Map.entry("CancelTrustedDeviceLogin", new Net_CancelEspPairing_Handler()),
            Map.entry("GetTrustedDeviceLoginStatus", new Net_GetEspPairingStatus_Handler()),

            // --- blockchain ---
            Map.entry("AddBlock",           new Net_AddBlock_Handler()),
            Map.entry("BlockPublication",   new Net_BlockPublication_Handler()),
            Map.entry("GetBlockchainBlock", new Net_GetBlockchainBlock_Handler()),
            Map.entry("GetMyBlockchain",    new Net_GetMyBlockchain_Handler()),

            // --- key rotation ---
            Map.entry("KeyRotationStart",    new Net_KeyRotationStart_Handler()),
            Map.entry("KeyRotationStatus",   new Net_KeyRotationStatus_Handler()),
            Map.entry("KeyRotationAddBlock", new Net_KeyRotationAddBlock_Handler()),
            Map.entry("KeyRotationFinishChain", new Net_KeyRotationFinishChain_Handler()),
            Map.entry("KeyRotationRotatePda", new Net_KeyRotationRotatePda_Handler()),
            Map.entry("KeyRotationContinue", new Net_KeyRotationContinue_Handler()),
            Map.entry("KeyRotationAbort", new Net_KeyRotationAbort_Handler()),

            // --- userParams ---
            Map.entry("UpsertUserParam",    new Net_UpsertUserParam_Handler()),
            Map.entry("GetUserParam",       new Net_GetUserParam_Handler()),
            Map.entry("ListUserParams",     new Net_ListUserParams_Handler()),

            // --- userSettings ---
            Map.entry("UpsertUserSetting",  new Net_UpsertUserSetting_Handler()),
            Map.entry("DeleteUserSetting",  new Net_UpsertUserSetting_Handler()),
            Map.entry("GetUserSetting",     new Net_GetUserSetting_Handler()),
            Map.entry("ListUserSettings",   new Net_ListUserSettings_Handler()),

            // --- connections ---
            Map.entry("GetFriendsLists",    new Net_GetFriendsLists_Handler()),
            Map.entry("ListSubscriptionsFeed", new Net_ListSubscriptionsFeed_Handler()),
            Map.entry("GetChannelMessages", new Net_GetChannelMessages_Handler()),
            Map.entry("GetPersonalDiary", new Net_GetPersonalDiary_Handler()),
            Map.entry("GetMessageThread", new Net_GetMessageThread_Handler()),
            Map.entry("GetMessageLikes", new Net_GetMessageLikes_Handler()),
            Map.entry("GetSupportTotals", new Net_GetSupportTotals_Handler()),
            Map.entry("GetSupportStats", new Net_GetSupportStats_Handler()),
            Map.entry("GetSupportHistory", new Net_GetSupportHistory_Handler()),
            Map.entry("GetGroupDialog", new Net_GetGroupDialog_Handler()),
            Map.entry("ListGroupChats200", new Net_ListGroupChats200_Handler()),
            Map.entry("GetChannelsCounters", new Net_GetChannelsCounters_Handler()),
            Map.entry("GetUserCounters", new Net_GetUserCounters_Handler()),
            Map.entry("SetChannelReadState", new Net_SetChannelReadState_Handler()),
            Map.entry("ListContacts", new Net_ListContacts_Handler()),
            Map.entry("GetUserConnectionsGraph", new Net_GetUserConnectionsGraph_Handler()),
            Map.entry("ListUserProfileRelations", new Net_ListUserProfileRelations_Handler()),
            Map.entry("ListUserProfileChannels", new Net_ListUserProfileChannels_Handler()),
            Map.entry("AddCloseFriend", new Net_AddCloseFriend_Handler()),
            Map.entry("GetNotifications", new Net_GetNotifications_Handler()),
            Map.entry("SetNotificationState", new Net_SetNotificationState_Handler()),

            // --- direct messages / push ---
            Map.entry("UpsertPushToken", new Net_UpsertPushToken_Handler()),
            Map.entry("SendTestWebPush", new Net_SendTestWebPush_Handler()),
            Map.entry("SendMessagePair", new Net_SendMessagePair_Handler()),
            Map.entry("ReceiveIncomingMessage", new Net_ReceiveIncomingMessage_Handler()),
            Map.entry("DeleteMessage", new Net_DeleteMessage_Handler()),
            Map.entry("DeleteConversation", new Net_DeleteConversation_Handler()),
            Map.entry("GetDirectMessages", new Net_GetDirectMessages_Handler()),
            Map.entry("ReencryptDirectMessage", new Net_ReencryptDirectMessage_Handler()),
            Map.entry("AckSessionDelivery", new Net_AckSessionDelivery_Handler()),
            Map.entry("CallInviteBroadcast", new Net_CallInviteBroadcast_Handler()),
            Map.entry("CallSignalToSession", new Net_CallSignalToSession_Handler()),
            Map.entry("SendSignal", new Net_SendSignal_Handler()),

            // --- system ---
            Map.entry("ServerHello",        new Net_ServerHello_Handler()),
            Map.entry("Ping",               new Net_Ping_Handler()),
            Map.entry("GetServerInfo",      new Net_GetServerInfo_Handler()),
            Map.entry("ListBlockchainHeads", new Net_ListBlockchainHeads_Handler()),
            Map.entry("GetCallIceConfig",   new Net_GetCallIceConfig_Handler()),
            Map.entry("ClientErrorLog",     new Net_ClientErrorLog_Handler()),
            Map.entry("ClientDebugLog",     new Net_ClientDebugLog_Handler()),
            Map.entry("CallDeliveryReport", new Net_CallDeliveryReport_Handler())

            // --- subscriptions ---
//            Map.entry("ListSubscribedChannels", new Net_GetSubscribedChannels_Handler())
    );

    private static final Map<String, Class<? extends Net_Request>> REQUEST_TYPES = Map.ofEntries(
            Map.entry("GetUser",            Net_GetUser_Request.class),
            Map.entry("SearchUsers",        Net_SearchUsers_Request.class),
            Map.entry("SearchChannels",     Net_SearchChannels_Request.class),

            // --- Registration ---
            Map.entry("GetNamespaces", Net_Registration_Request.class),
            Map.entry("CheckRegistrationLogin", Net_Registration_Request.class),
            Map.entry("CheckRegistrationEmail", Net_Registration_Request.class),
            Map.entry("StartFreeRegistration", Net_Registration_Request.class),
            Map.entry("ConfirmFreeRegistration", Net_Registration_Request.class),
            Map.entry("GetRegistrationStatus", Net_Registration_Request.class),

            // --- auth ---
            Map.entry("ResolveLoginForAuth", Net_ResolveLoginForAuth_Request.class),
            Map.entry("AuthChallenge",      Net_AuthChallenge_Request.class),
            Map.entry("CreateAuthSession",  Net_CreateAuthSession_Request.class),
            Map.entry("CloseActiveSession", Net_CloseActiveSession_Request.class),
            Map.entry("CloseOtherSessions", Net_CloseOtherSessions_Request.class),
            Map.entry("ListSessions",       Net_ListSessions_Request.class),

            // --- NEW v2 ---
            Map.entry("SessionChallenge",   Net_SessionChallenge_Request.class),
            Map.entry("SessionLogin",       Net_SessionLogin_Request.class),
            Map.entry("UpsertEspPairingSettings", Net_UpsertEspPairingSettings_Request.class),
            Map.entry("StartEspPairing", Net_StartEspPairing_Request.class),
            Map.entry("ListEspPairingRequests", Net_ListEspPairingRequests_Request.class),
            Map.entry("ApproveEspPairing", Net_ApproveEspPairing_Request.class),
            Map.entry("RejectEspPairing", Net_RejectEspPairing_Request.class),
            Map.entry("CancelEspPairing", Net_CancelEspPairing_Request.class),
            Map.entry("GetEspPairingStatus", Net_GetEspPairingStatus_Request.class),
            Map.entry("GetTrustedDeviceLoginSettings", Net_GetTrustedDeviceLoginSettings_Request.class),
            Map.entry("UpsertTrustedDeviceLoginSettings", Net_UpsertEspPairingSettings_Request.class),
            Map.entry("StartTrustedDeviceLogin", Net_StartEspPairing_Request.class),
            Map.entry("ListTrustedDeviceLoginRequests", Net_ListEspPairingRequests_Request.class),
            Map.entry("ApproveTrustedDeviceLogin", Net_ApproveEspPairing_Request.class),
            Map.entry("RejectTrustedDeviceLogin", Net_RejectEspPairing_Request.class),
            Map.entry("CancelTrustedDeviceLogin", Net_CancelEspPairing_Request.class),
            Map.entry("GetTrustedDeviceLoginStatus", Net_GetEspPairingStatus_Request.class),

            // --- blockchain ---
            Map.entry("AddBlock",           Net_AddBlock_Request.class),
            Map.entry("BlockPublication",   Net_BlockPublication_Request.class),
            Map.entry("GetBlockchainBlock", Net_GetBlockchainBlock_Request.class),
            Map.entry("GetMyBlockchain",    Net_GetMyBlockchain_Request.class),

            // --- key rotation ---
            Map.entry("KeyRotationStart",    Net_KeyRotationStart_Request.class),
            Map.entry("KeyRotationStatus",   Net_KeyRotationStatus_Request.class),
            Map.entry("KeyRotationAddBlock", Net_KeyRotationAddBlock_Request.class),
            Map.entry("KeyRotationFinishChain", Net_KeyRotationFinishChain_Request.class),
            Map.entry("KeyRotationRotatePda", Net_KeyRotationRotatePda_Request.class),
            Map.entry("KeyRotationContinue", Net_KeyRotationContinue_Request.class),
            Map.entry("KeyRotationAbort", Net_KeyRotationAbort_Request.class),

            // --- userParams ---
            Map.entry("UpsertUserParam",    Net_UpsertUserParam_Request.class),
            Map.entry("GetUserParam",       Net_GetUserParam_Request.class),
            Map.entry("ListUserParams",     Net_ListUserParams_Request.class),

            // --- userSettings ---
            Map.entry("UpsertUserSetting",  Net_UpsertUserSetting_Request.class),
            Map.entry("DeleteUserSetting",  Net_UpsertUserSetting_Request.class),
            Map.entry("GetUserSetting",     Net_GetUserSetting_Request.class),
            Map.entry("ListUserSettings",   Net_ListUserSettings_Request.class),

            // --- connections ---
            Map.entry("GetFriendsLists",    Net_GetFriendsLists_Request.class),
            Map.entry("ListSubscriptionsFeed", Net_ListSubscriptionsFeed_Request.class),
            Map.entry("GetChannelMessages", Net_GetChannelMessages_Request.class),
            Map.entry("GetPersonalDiary", Net_GetPersonalDiary_Request.class),
            Map.entry("GetMessageThread", Net_GetMessageThread_Request.class),
            Map.entry("GetMessageLikes", Net_GetMessageLikes_Request.class),
            Map.entry("GetSupportTotals", Net_GetSupportTotals_Request.class),
            Map.entry("GetSupportStats", Net_GetSupportStats_Request.class),
            Map.entry("GetSupportHistory", Net_GetSupportHistory_Request.class),
            Map.entry("GetGroupDialog", Net_GetGroupDialog_Request.class),
            Map.entry("ListGroupChats200", Net_ListGroupChats200_Request.class),
            Map.entry("GetChannelsCounters", Net_GetChannelsCounters_Request.class),
            Map.entry("GetUserCounters", Net_GetUserCounters_Request.class),
            Map.entry("SetChannelReadState", Net_SetChannelReadState_Request.class),
            Map.entry("ListContacts", Net_ListContacts_Request.class),
            Map.entry("GetUserConnectionsGraph", Net_GetUserConnectionsGraph_Request.class),
            Map.entry("ListUserProfileRelations", Net_ListUserProfileRelations_Request.class),
            Map.entry("ListUserProfileChannels", Net_ListUserProfileChannels_Request.class),
            Map.entry("AddCloseFriend", Net_AddCloseFriend_Request.class),
            Map.entry("GetNotifications", Net_GetNotifications_Request.class),
            Map.entry("SetNotificationState", Net_SetNotificationState_Request.class),

            // --- direct messages / push ---
            Map.entry("UpsertPushToken", Net_UpsertPushToken_Request.class),
            Map.entry("SendTestWebPush", Net_SendTestWebPush_Request.class),
            Map.entry("SendMessagePair", Net_SendMessagePair_Request.class),
            Map.entry("ReceiveIncomingMessage", Net_ReceiveIncomingMessage_Request.class),
            Map.entry("DeleteMessage", Net_DeleteMessage_Request.class),
            Map.entry("DeleteConversation", Net_DeleteConversation_Request.class),
            Map.entry("GetDirectMessages", Net_GetDirectMessages_Request.class),
            Map.entry("ReencryptDirectMessage", Net_ReencryptDirectMessage_Request.class),
            Map.entry("AckSessionDelivery", Net_AckSessionDelivery_Request.class),
            Map.entry("CallInviteBroadcast", Net_CallInviteBroadcast_Request.class),
            Map.entry("CallSignalToSession", Net_CallSignalToSession_Request.class),
            Map.entry("SendSignal", Net_SendSignal_Request.class),

            // --- system ---
            Map.entry("ServerHello",        Net_ServerHello_Request.class),
            Map.entry("Ping",               Net_Ping_Request.class),
            Map.entry("GetServerInfo",      Net_GetServerInfo_Request.class),
            Map.entry("ListBlockchainHeads", Net_ListBlockchainHeads_Request.class),
            Map.entry("GetCallIceConfig",   Net_GetCallIceConfig_Request.class),
            Map.entry("ClientErrorLog",     Net_ClientErrorLog_Request.class),
            Map.entry("ClientDebugLog",     Net_ClientDebugLog_Request.class),
            Map.entry("CallDeliveryReport", Net_CallDeliveryReport_Request.class)
    );

    private JsonHandlerRegistry() { }

    public static Map<String, JsonMessageHandler> getHandlers() {
        return HANDLERS;
    }

    public static Map<String, Class<? extends Net_Request>> getRequestTypes() {
        return REQUEST_TYPES;
    }
}
