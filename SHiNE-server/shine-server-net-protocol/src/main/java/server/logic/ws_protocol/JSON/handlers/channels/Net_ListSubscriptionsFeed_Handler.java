package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_ListSubscriptionsFeed_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_ListSubscriptionsFeed_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.MsgSubType;
import shine.db.DbController;
import shine.db.dao.ChannelReadStateDAO;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class Net_ListSubscriptionsFeed_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_ListSubscriptionsFeed_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_ListSubscriptionsFeed_Request req = (Net_ListSubscriptionsFeed_Request) baseRequest;
        if (req.getLogin() == null || req.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_fields", "Некорректные поля: login");
        }

        try (Connection c = DbController.getInstance().getConnection()) {
            String canonicalLogin = ChannelsReadSupport.canonicalLogin(c, req.getLogin().trim());
            if (canonicalLogin == null) {
                return NetExceptionResponseFactory.error(req, 404, "user_not_found", "Пользователь не найден");
            }

            Net_ListSubscriptionsFeed_Response resp = new Net_ListSubscriptionsFeed_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(canonicalLogin);

            List<ChannelKey> own = loadOwnChannels(c, canonicalLogin);
            List<ChannelKey> followedUsersChannels = loadFollowedChannels(c, canonicalLogin, true);
            List<ChannelKey> followedChannels = loadFollowedChannels(c, canonicalLogin, false);

            resp.setOwnedChannels(buildSummaries(c, canonicalLogin, own));
            resp.setFollowedUsersChannels(buildSummaries(c, canonicalLogin, followedUsersChannels));
            resp.setFollowedChannels(buildSummaries(c, canonicalLogin, followedChannels));

            return resp;
        } catch (Exception e) {
            log.error("ListSubscriptionsFeed failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Внутренняя ошибка сервера");
        }
    }

    private List<Net_ListSubscriptionsFeed_Response.ChannelSummary> buildSummaries(Connection c, String viewerLogin, List<ChannelKey> keys) throws Exception {
        List<Net_ListSubscriptionsFeed_Response.ChannelSummary> out = new ArrayList<>();
        Map<String, String> officialLogins = new HashMap<>();
        for (ChannelKey key : keys) {
            Net_ListSubscriptionsFeed_Response.ChannelSummary row = new Net_ListSubscriptionsFeed_Response.ChannelSummary();
            Net_ListSubscriptionsFeed_Response.ChannelRef channelRef = new Net_ListSubscriptionsFeed_Response.ChannelRef();
            ChannelsReadSupport.ChannelMeta meta = ChannelsReadSupport.detectChannelMeta(c, key.ownerBch, key.rootNumber);
            channelRef.setOwnerLogin(ChannelsReadSupport.officialLogin(c, officialLogins, key.ownerLogin));
            channelRef.setOwnerBlockchainName(key.ownerBch);
            channelRef.setChannelName(meta.channelName);
            channelRef.setDisplayName(meta.displayName == null || meta.displayName.isBlank() ? meta.channelName : meta.displayName);
            channelRef.setChannelDescription(meta.channelDescription);
            channelRef.setAvaAr(meta.avaAr);
            channelRef.setAvaPr(meta.avaPr);
            channelRef.setAvaSize(meta.avaSize);
            channelRef.setMetaUpdatedAtMs(meta.metaUpdatedAtMs);
            channelRef.setChannelTypeCode(meta.channelTypeCode);
            channelRef.setChannelTypeVersion(meta.channelTypeVersion);
            channelRef.setPersonal(meta.channelTypeCode == 100);
            channelRef.setDeleted(meta.deleted);
            channelRef.setDeletedAtMs(meta.deletedAtMs);
            channelRef.setDeletedBlockNumber(meta.deletedBlockNumber);

            Net_ListSubscriptionsFeed_Response.BlockRef rootRef = new Net_ListSubscriptionsFeed_Response.BlockRef();
            rootRef.setBlockNumber(key.rootNumber);
            rootRef.setBlockHash(ChannelsReadSupport.toHex(key.rootNumber == 0 && key.ownerLogin.equalsIgnoreCase(viewerLogin) ? ChannelsReadSupport.publicationsRootHash(c, key.ownerBch) : key.rootHash));
            channelRef.setChannelRoot(rootRef);

            row.setChannel(channelRef);
            int messagesCount = ChannelsReadSupport.countPosts(c, key.ownerBch, key.rootNumber);
            row.setMessagesCount(messagesCount);
            boolean ownChannel = key.ownerLogin != null && key.ownerLogin.equalsIgnoreCase(viewerLogin);
            ChannelReadStateDAO.ReadState readState = ownChannel || meta.channelName == null
                    ? null
                    : ChannelReadStateDAO.getInstance().get(c, viewerLogin, key.ownerBch, meta.channelName);
            row.setReadStateInitialized(readState != null);
            row.setReadCount(readState == null ? 0L : Math.min(messagesCount, Math.max(0L, readState.readCount())));
            row.setUnreadCount(readState == null ? 0 : (int) Math.min(Integer.MAX_VALUE, readState.unreadCount()));

            ChannelsReadSupport.PostBlock lastPost = ChannelsReadSupport.loadLastPost(c, key.ownerBch, key.rootNumber);
            if (lastPost != null) {
                ChannelsReadSupport.PostBlock actual = ChannelsReadSupport.loadLastVersion(c, key.ownerBch, lastPost.blockNumber, lastPost.blockHash);
                if (actual == null) actual = lastPost;

                ChannelsReadSupport.TextInfo textInfo = ChannelsReadSupport.parseTextAndTime(actual.blockBytes);
                Net_ListSubscriptionsFeed_Response.LastMessage lm = new Net_ListSubscriptionsFeed_Response.LastMessage();
                Net_ListSubscriptionsFeed_Response.BlockRef msgRef = new Net_ListSubscriptionsFeed_Response.BlockRef();
                msgRef.setBlockNumber(actual.blockNumber);
                msgRef.setBlockHash(ChannelsReadSupport.toHex(actual.blockHash));
                lm.setMessageRef(msgRef);
                lm.setText(textInfo.text);
                lm.setCreatedAtMs(textInfo.createdAtMs);
                lm.setAuthorLogin(ChannelsReadSupport.officialLogin(c, officialLogins, actual.login));
                lm.setAuthorBlockchainName(actual.bchName);
                row.setLastMessage(lm);
            }

            out.add(row);
        }
        return out;
    }

    // Общий реестр включает FREE_CERT и пользователей, зарегистрированных через Solana.
    private List<ChannelKey> loadOwnChannels(Connection c, String canonicalLogin) throws Exception {
        List<ChannelKey> out = new ArrayList<>();
        String activeBch = null;
        try (PreparedStatement ps=c.prepareStatement("SELECT blockchain_name FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1")){
            ps.setString(1,canonicalLogin);try(ResultSet rs=ps.executeQuery()){if(rs.next())activeBch=rs.getString(1);}
        }
        if(activeBch==null||activeBch.isBlank())return out;
        out.add(new ChannelKey(canonicalLogin,activeBch,0,new byte[32]));
        try(PreparedStatement ps=c.prepareStatement("SELECT owner_bch_name,channel_root_block_number,channel_root_block_hash FROM channel_names_state WHERE LOWER(owner_login)=LOWER(?) ORDER BY channel_root_block_number")){
            ps.setString(1,canonicalLogin);try(ResultSet rs=ps.executeQuery()){while(rs.next())out.add(new ChannelKey(canonicalLogin,rs.getString(1),rs.getInt(2),rs.getBytes(3)));}
        }
        return out;
    }

    private List<ChannelKey> loadFollowedChannels(Connection c, String canonicalLogin, boolean onlyUserRoots) throws Exception {
        List<ChannelKey> out = new ArrayList<>();
        String sql = """
            SELECT cs.to_login,
                   COALESCE(cn.owner_bch_name,(SELECT su.blockchain_name FROM user_identity_current su WHERE LOWER(su.login)=LOWER(cs.to_login) LIMIT 1)) AS to_bch_name,
                   COALESCE(cs.to_block_number,0) AS root_number, cs.to_block_hash
            FROM connections_state cs
            LEFT JOIN channel_names_state cn ON LOWER(cn.owner_login)=LOWER(cs.to_login) AND cn.channel_root_block_number=cs.to_block_number AND cn.channel_root_block_hash=cs.to_block_hash
            WHERE LOWER(cs.login)=LOWER(?) AND cs.rel_type=?
            ORDER BY cs.to_login, root_number
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, canonicalLogin);
            ps.setInt(2, MsgSubType.CONNECTION_FOLLOW);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int rootNumber = rs.getInt("root_number");
                    if (onlyUserRoots && rootNumber != 0) continue;
                    if (!onlyUserRoots && rootNumber == 0) continue;
                    if (rs.getString("to_bch_name") == null) continue;
                    out.add(new ChannelKey(
                            rs.getString("to_login"),
                            rs.getString("to_bch_name"),
                            rootNumber,
                            rs.getBytes("to_block_hash")
                    ));
                }
            }
        }
        return out;
    }

    private static final class ChannelKey {
        final String ownerLogin;
        final String ownerBch;
        final int rootNumber;
        final byte[] rootHash;

        private ChannelKey(String ownerLogin, String ownerBch, int rootNumber, byte[] rootHash) {
            this.ownerLogin = ownerLogin;
            this.ownerBch = ownerBch;
            this.rootNumber = rootNumber;
            this.rootHash = rootHash;
        }
    }
}
