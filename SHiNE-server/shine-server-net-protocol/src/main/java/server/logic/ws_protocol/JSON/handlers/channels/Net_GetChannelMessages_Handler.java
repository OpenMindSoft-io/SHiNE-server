package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.MsgSubType;
import utils.blockchain.BlockchainNameUtil;
import blockchain.body.CreateChannelBody;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class Net_GetChannelMessages_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetChannelMessages_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetChannelMessages_Request req = (Net_GetChannelMessages_Request) baseRequest;
        if (req.getChannel() == null
                || req.getChannel().getOwnerBlockchainName() == null
                || req.getChannel().getOwnerBlockchainName().isBlank()
                || req.getChannel().getChannelRootBlockNumber() == null) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_fields", "Некорректные поля channel");
        }

        // limit is optional. null/0 means "return the whole channel".
        // Positive values are kept for backwards-compatible callers that still want a bounded response.
        int limit = req.getLimit() == null ? 0 : req.getLimit();
        if (limit < 0) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_limit", "Некорректный limit");
        }

        boolean asc = req.getSort() == null || !"desc".equalsIgnoreCase(req.getSort());

        try (Connection c = DbController.getInstance().getConnection()) {
            Map<String, String> officialLogins = new HashMap<>();
            String viewerLogin = ctx != null ? ctx.getLogin() : null;
            if (viewerLogin == null || viewerLogin.isBlank()) {
                viewerLogin = ChannelsReadSupport.canonicalLogin(c, req.getLogin());
            }
            String ownerBch = req.getChannel().getOwnerBlockchainName();
            int lineCode = req.getChannel().getChannelRootBlockNumber();

            Net_GetChannelMessages_Response resp = new Net_GetChannelMessages_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);

            Net_GetChannelMessages_Response.Channel channel = new Net_GetChannelMessages_Response.Channel();
            channel.setOwnerBlockchainName(ownerBch);
            channel.setOwnerLogin(ChannelsReadSupport.officialLogin(c, officialLogins, BlockchainNameUtil.loginFromBlockchainName(ownerBch)));
            ChannelsReadSupport.ChannelMeta meta = ChannelsReadSupport.detectChannelMeta(c, ownerBch, lineCode);
            channel.setChannelName(meta.channelName);
            channel.setDisplayName(meta.displayName == null || meta.displayName.isBlank() ? meta.channelName : meta.displayName);
            channel.setChannelDescription(meta.channelDescription);
            channel.setAvaAr(meta.avaAr);
            channel.setAvaPr(meta.avaPr);
            channel.setAvaSize(meta.avaSize);
            channel.setMetaUpdatedAtMs(meta.metaUpdatedAtMs);
            channel.setCreatedAtMs(meta.createdAtMs);
            channel.setChannelTypeCode(meta.channelTypeCode);
            channel.setChannelTypeVersion(meta.channelTypeVersion);
            channel.setSubscribersCount(loadSubscribersCount(c, ownerBch, lineCode, meta.channelTypeCode));
            channel.setDeleted(meta.deleted);
            channel.setDeletedAtMs(meta.deletedAtMs);
            channel.setDeletedBlockNumber(meta.deletedBlockNumber);
            Net_GetChannelMessages_Response.BlockRef rootRef = new Net_GetChannelMessages_Response.BlockRef();
            rootRef.setBlockNumber(lineCode);
            rootRef.setBlockHash(lineCode == 0 ? ChannelsReadSupport.toHex(ChannelsReadSupport.publicationsRootHash(c, ownerBch)) : req.getChannel().getChannelRootBlockHash());
            channel.setChannelRoot(rootRef);
            resp.setChannel(channel);

            List<Net_GetChannelMessages_Response.ChannelMetaEvent> metaEvents = new ArrayList<>();
            for (ChannelsReadSupport.MetaEvent event : ChannelsReadSupport.channelMetaEvents(c, ownerBch, lineCode)) {
                Net_GetChannelMessages_Response.ChannelMetaEvent outEvent = new Net_GetChannelMessages_Response.ChannelMetaEvent();
                outEvent.setKind(event.kind);
                Net_GetChannelMessages_Response.BlockRef eventRef = new Net_GetChannelMessages_Response.BlockRef();
                eventRef.setBlockNumber(event.blockNumber);
                eventRef.setBlockHash(ChannelsReadSupport.toHex(event.blockHash));
                outEvent.setMessageRef(eventRef);
                outEvent.setAuthorLogin(ChannelsReadSupport.officialLogin(c, officialLogins, event.login));
                outEvent.setAuthorBlockchainName(event.bchName);
                outEvent.setLineStep(event.lineStep);
                outEvent.setCreatedAtMs(event.createdAtMs);
                outEvent.setTitle(event.title);
                outEvent.setDescription(event.description);
                outEvent.setAvaAr(event.avaAr);
                outEvent.setAvaPr(event.avaPr);
                outEvent.setAvaSize(event.avaSize);
                metaEvents.add(outEvent);
            }
            resp.setMetaEvents(metaEvents);

            List<ChannelsReadSupport.PostBlock> posts = new ArrayList<>(
                    ChannelsReadSupport.channelPosts(c, ownerBch, lineCode, limit, asc)
            );
            if (meta.channelTypeCode == (CreateChannelBody.CHANNEL_TYPE_PERSONAL & 0xFFFF)) {
                String ownerLogin = BlockchainNameUtil.loginFromBlockchainName(ownerBch);
                ChannelsReadSupport.PairChannelSelector pair = ChannelsReadSupport.findPersonalPairChannel(c, ownerLogin, meta.channelName);
                if (pair != null) {
                    posts.addAll(ChannelsReadSupport.channelPosts(
                            c,
                            pair.ownerBlockchainName,
                            pair.channelRootBlockNumber,
                            limit,
                            asc
                    ));
                    posts = ChannelsReadSupport.mergeSortedByTime(posts);
                    if (!asc) {
                        java.util.Collections.reverse(posts);
                    }
                    if (limit > 0 && posts.size() > limit) {
                        posts = new ArrayList<>(posts.subList(0, limit));
                    }
                }
            }
            List<Net_GetChannelMessages_Response.MessageItem> items = new ArrayList<>();

            for (ChannelsReadSupport.PostBlock post : posts) {
                Net_GetChannelMessages_Response.MessageItem item = new Net_GetChannelMessages_Response.MessageItem();
                Net_GetChannelMessages_Response.BlockRef msgRef = new Net_GetChannelMessages_Response.BlockRef();
                msgRef.setBlockNumber(post.blockNumber);
                msgRef.setBlockHash(ChannelsReadSupport.toHex(post.blockHash));
                item.setMessageRef(msgRef);
                item.setSupportStarCents(post.supportStarCents);
                item.setMsgSubType(post.msgSubType);
                item.setAuthorLogin(ChannelsReadSupport.officialLogin(c, officialLogins, post.login));
                item.setAuthorBlockchainName(post.bchName);
                item.setLineStep(post.thisLineNumber);
                item.setTargetBlockchainName(post.toBchName);
                item.setTargetBlockNumber(post.toBlockNumber);
                item.setTargetBlockHash(ChannelsReadSupport.toHex(post.toBlockHash));

                List<Net_GetChannelMessages_Response.VersionItem> versionsOut = new ArrayList<>();
                int index = 1;

                ChannelsReadSupport.TextInfo postText = ChannelsReadSupport.parseTextAndTime(post.blockBytes);
                Net_GetChannelMessages_Response.VersionItem v1 = new Net_GetChannelMessages_Response.VersionItem();
                v1.setVersionIndex(index++);
                v1.setBlockNumber(post.blockNumber);
                v1.setBlockHash(ChannelsReadSupport.toHex(post.blockHash));
                v1.setText(postText.text);
                v1.setAttachmentMetadataValid(postText.attachmentMetadataValid);
                v1.setCreatedAtMs(postText.createdAtMs);
                ChannelsReadSupport.setStorageInfo(v1, post.dataItemId, post.arweavePublishPending, post.arweavePublishedAtMs, post.blockBytes);
                versionsOut.add(v1);

                if (ChannelsReadSupport.supportsEditPostVersions(post.msgSubType)) {
                    List<ChannelsReadSupport.PostBlock> edits = ChannelsReadSupport.versionsForPost(c, post.bchName, post.blockNumber, post.blockHash);
                    for (ChannelsReadSupport.PostBlock edit : edits) {
                        ChannelsReadSupport.TextInfo editText = ChannelsReadSupport.parseTextAndTime(edit.blockBytes);
                        Net_GetChannelMessages_Response.VersionItem ve = new Net_GetChannelMessages_Response.VersionItem();
                        ve.setVersionIndex(index++);
                        ve.setBlockNumber(edit.blockNumber);
                        ve.setBlockHash(ChannelsReadSupport.toHex(edit.blockHash));
                        ve.setText(editText.text);
                        ve.setAttachmentMetadataValid(editText.attachmentMetadataValid);
                        ve.setCreatedAtMs(editText.createdAtMs);
                        ChannelsReadSupport.setStorageInfo(ve, edit.dataItemId, edit.arweavePublishPending, edit.arweavePublishedAtMs, edit.blockBytes);
                        versionsOut.add(ve);
                    }
                }

                item.setVersions(versionsOut);
                item.setVersionsTotal(versionsOut.size());
                item.setAttachmentMetadataValid(v1.isAttachmentMetadataValid());
                item.setArweaveDataItemId(v1.getArweaveDataItemId());
                item.setArweavePublishPending(v1.getArweavePublishPending());
                item.setArweavePublishedAtMs(v1.getArweavePublishedAtMs());
                item.setSignedDataItemBytes(v1.getSignedDataItemBytes());

                Net_GetChannelMessages_Response.VersionItem lastV = versionsOut.get(versionsOut.size() - 1);
                item.setText(lastV.getText());
                item.setCreatedAtMs(postText.createdAtMs);

                int[] stats = ChannelsReadSupport.loadStats(c, ownerBch, post.blockNumber, post.blockHash);
                item.setLikesCount(stats[0]);
                item.setPrimaryLikesCount(stats[3]);
                item.setShiningLikesCount(stats[4]);
                item.setRepliesCount(stats[1]);
                item.setRatingsCount(stats[2]);
                try (PreparedStatement support = c.prepareStatement("""
                        SELECT COALESCE(SUM(amount_star_cents),0) FROM solana_support_content_totals
                        WHERE target_type=2 AND message_block_number=? AND message_block_hash=?
                        """)) {
                    support.setInt(1, post.blockNumber);
                    support.setString(2, ChannelsReadSupport.toHex(post.blockHash));
                    try (ResultSet supportRow = support.executeQuery()) {
                        if (supportRow.next()) item.setSupportStarCents(supportRow.getBigDecimal(1).toBigIntegerExact().toString());
                    }
                }
                item.setLikedByMe(ChannelsReadSupport.isLikedByLogin(c, viewerLogin, post.bchName, post.blockNumber, post.blockHash));

                items.add(item);
            }

            resp.setMessages(items);
            return resp;
        } catch (Exception e) {
            log.error("GetChannelMessages failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Внутренняя ошибка сервера");
        }
    }

    private static int loadSubscribersCount(Connection c, String ownerBch, int rootNumber, int channelTypeCode) {
        if (rootNumber == 0) {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(DISTINCT LOWER(login)) FROM connections_state WHERE LOWER(to_login)=LOWER(?) AND rel_type=30 AND to_block_number=0")) {
                ps.setString(1, BlockchainNameUtil.loginFromBlockchainName(ownerBch));
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
            } catch (Exception e) {
                log.warn("GetChannelMessages: не удалось загрузить подписчиков публикаций {}", ownerBch, e);
                return 0;
            }
        }
        if (channelTypeCode != (CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF)) {
            return 0;
        }
        String sql = """
            SELECT subscribers_count
            FROM channel_stats_state
            WHERE LOWER(owner_login)=LOWER(?)
              AND channel_root_block_number = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, BlockchainNameUtil.loginFromBlockchainName(ownerBch));
            ps.setInt(2, rootNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0;
                return Math.max(0, rs.getInt("subscribers_count"));
            }
        } catch (Exception e) {
            log.warn("GetChannelMessages: не удалось загрузить subscribers_count для {}#{}", ownerBch, rootNumber, e);
            return 0;
        }
    }
}
