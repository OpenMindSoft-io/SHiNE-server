package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Response;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageThread_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetMessageThread_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.MsgSubType;
import shine.db.DbController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class Net_GetMessageThread_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetMessageThread_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetMessageThread_Request req = (Net_GetMessageThread_Request) baseRequest;
        if (req.getMessage() == null || req.getMessage().getBlockchainName() == null || req.getMessage().getBlockNumber() == null) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_fields", "Некорректные поля message");
        }

        int depthUp = req.getDepthUp() == null ? 20 : Math.max(0, req.getDepthUp());
        int depthDown = req.getDepthDown() == null ? 2 : Math.max(0, req.getDepthDown());
        int childLimit = req.getLimitChildrenPerNode() == null ? 50 : Math.max(1, req.getLimitChildrenPerNode());

        try (Connection c = DbController.getInstance().getConnection()) {
            Map<String, String> officialLogins = new HashMap<>();
            String viewerLogin = ctx != null ? ctx.getLogin() : null;
            if (viewerLogin == null || viewerLogin.isBlank()) {
                viewerLogin = ChannelsReadSupport.canonicalLogin(c, req.getLogin());
            }
            PostRow focusRow = findFocusRow(c, req.getMessage());
            if (focusRow == null) {
                return NetExceptionResponseFactory.error(req, 404, "message_not_found", "Сообщение не найдено");
            }

            Net_GetMessageThread_Response resp = new Net_GetMessageThread_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);

            resp.setFocus(toNode(c, focusRow, viewerLogin, officialLogins));

            List<Net_GetMessageThread_Response.MessageNode> ancestors = new ArrayList<>();
            PostRow cur = focusRow;
            for (int i = 0; i < depthUp; i++) {
                if (cur.toBlockNumber == null) break;
                PostRow parent;
                if (cur.msgSubType == MsgSubType.TEXT_RATING
                        && cur.toLogin != null && !cur.toLogin.isBlank()
                        && cur.toBlockHash != null && cur.toBlockHash.length == 32) {
                    parent = findByLogicalTarget(c, cur.toLogin, cur.toBlockNumber, cur.toBlockHash);
                } else {
                    // REPLY and other legacy thread links intentionally keep their existing physical-target behavior.
                    if (cur.toBchName == null) break;
                    parent = findByNumber(c, cur.toBchName, cur.toBlockNumber);
                }
                if (parent == null) break;
                ancestors.add(0, toNode(c, parent, viewerLogin, officialLogins));
                cur = parent;
            }
            resp.setAncestors(ancestors);

            resp.setDescendants(loadChildren(c, focusRow, depthDown, childLimit, viewerLogin, officialLogins));
            return resp;
        } catch (Exception e) {
            log.error("GetMessageThread failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Внутренняя ошибка сервера");
        }
    }

    private PostRow findFocusRow(Connection c, Net_GetMessageThread_Request.MessageSelector selector) throws Exception {
        String blockchainName = String.valueOf(selector.getBlockchainName() == null ? "" : selector.getBlockchainName()).trim();
        int blockNumber = selector.getBlockNumber();
        byte[] blockHash = parseOptionalHash(selector.getBlockHash());

        if (blockHash != null) {
            PostRow exact = findByNumberAndHash(c, blockchainName, blockNumber, blockHash);
            if (exact != null) return exact;
        }

        PostRow byNumber = findByNumber(c, blockchainName, blockNumber);
        if (byNumber != null) return byNumber;

        return null;
    }

    private List<Net_GetMessageThread_Response.MessageNodeTree> loadChildren(Connection c, PostRow parent, int depthDown, int childLimit, String viewerLogin, Map<String, String> officialLogins) throws Exception {
        if (depthDown <= 0) return List.of();
        List<PostRow> replies = findRepliesAndRatings(c, parent.bchName, parent.blockNumber, parent.blockHash, childLimit);
        List<Net_GetMessageThread_Response.MessageNodeTree> out = new ArrayList<>();
        for (PostRow row : replies) {
            Net_GetMessageThread_Response.MessageNodeTree t = new Net_GetMessageThread_Response.MessageNodeTree();
            t.setNode(toNode(c, row, viewerLogin, officialLogins));
            t.setChildren(loadChildren(c, row, depthDown - 1, childLimit, viewerLogin, officialLogins));
            out.add(t);
        }
        return out;
    }

    private List<PostRow> findRepliesAndRatings(Connection c, String toBchName, int toBlockNumber, byte[] toBlockHash, int limit) throws Exception {
        String targetLogin = ChannelsReadSupport.loginFromChainName(toBchName);
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_login,to_bch_name,to_block_number,to_block_hash,line_code,msg_sub_type,this_line_number
            FROM blocks
            WHERE msg_type=1
              AND to_block_number=? AND to_block_hash=?
              AND (
                    (msg_sub_type=? AND (LOWER(to_login)=LOWER(?) OR to_bch_name=?))
                 OR (msg_sub_type=? AND LOWER(to_login)=LOWER(?))
              )
              AND fork_number=shine_active_fork(login,block_number)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, toBlockNumber);
            ps.setBytes(2, toBlockHash);
            // REPLY keeps its legacy physical-target lookup intentionally.
            ps.setInt(3, MsgSubType.TEXT_REPLY);
            ps.setString(4, targetLogin);
            ps.setString(5, toBchName);
            // RATING follows the Stage 2 logical target identity.
            ps.setInt(6, MsgSubType.TEXT_RATING);
            ps.setString(7, targetLogin);
            try (ResultSet rs = ps.executeQuery()) {
                List<PostRow> out = new ArrayList<>();
                while (rs.next()) out.add(mapRow(rs));
                out.sort(Comparator
                        .comparingLong((PostRow row) -> ChannelsReadSupport.parseTextAndTime(row.blockBytes).createdAtMs)
                        .thenComparing(row -> String.valueOf(row.bchName))
                        .thenComparingInt(row -> row.blockNumber));
                if (out.size() > limit) {
                    return new ArrayList<>(out.subList(0, limit));
                }
                return out;
            }
        }
    }

    private PostRow findByLogicalTarget(Connection c, String login, int blockNumber, byte[] blockHash) throws Exception {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_login,to_bch_name,to_block_number,to_block_hash,line_code,msg_sub_type,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND block_number=? AND block_hash=?
              AND fork_number=shine_active_fork(login,block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            ps.setInt(2, blockNumber);
            ps.setBytes(3, blockHash);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    private PostRow findByNumber(Connection c, String bchName, int blockNumber) throws Exception {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_login,to_bch_name,to_block_number,to_block_hash,line_code,msg_sub_type,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND block_number=?
              AND fork_number=shine_active_fork(login,block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String login=ChannelsReadSupport.loginFromChainName(bchName);
            ps.setString(1, login);
            ps.setInt(2, blockNumber);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    private PostRow findByNumberAndHash(Connection c, String bchName, int blockNumber, byte[] blockHash) throws Exception {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_login,to_bch_name,to_block_number,to_block_hash,line_code,msg_sub_type,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND block_number=? AND block_hash=?
              AND fork_number=shine_active_fork(login,block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String login=ChannelsReadSupport.loginFromChainName(bchName);
            ps.setString(1, login);
            ps.setInt(2, blockNumber);
            ps.setBytes(3, blockHash);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    private byte[] parseOptionalHash(String hex) {
        String value = String.valueOf(hex == null ? "" : hex).trim();
        if (value.isEmpty()) return null;
        try {
            return ChannelsReadSupport.hexToBytes(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private PostRow mapRow(ResultSet rs) throws Exception {
        PostRow row = new PostRow();
        row.login = rs.getString("login");
        row.bchName = rs.getString("bch_name");
        row.blockNumber = rs.getInt("block_number");
        row.blockHash = rs.getBytes("block_hash");
        row.blockBytes = rs.getBytes("block_bytes");
        row.dataItemId = rs.getBytes("data_item_id");
        row.arweavePublishPending = rs.getBoolean("arweave_publish_pending");
        row.arweavePublishedAtMs = (Long) rs.getObject("arweave_published_at_ms");
        row.toLogin = rs.getString("to_login");
        row.toBchName = rs.getString("to_bch_name");
        row.toBlockNumber = (Integer) rs.getObject("to_block_number");
        row.toBlockHash = rs.getBytes("to_block_hash");
        row.lineCode = (Integer) rs.getObject("line_code");
        row.msgSubType = rs.getInt("msg_sub_type");
        row.thisLineNumber = (Integer) rs.getObject("this_line_number");
        return row;
    }

    private Net_GetMessageThread_Response.MessageNode toNode(Connection c, PostRow row, String viewerLogin, Map<String, String> officialLogins) throws Exception {
        Net_GetMessageThread_Response.MessageNode node = new Net_GetMessageThread_Response.MessageNode();
        Net_GetChannelMessages_Response.BlockRef ref = new Net_GetChannelMessages_Response.BlockRef();
        ref.setBlockNumber(row.blockNumber);
        ref.setBlockHash(ChannelsReadSupport.toHex(row.blockHash));
        node.setMessageRef(ref);
        node.setMsgSubType(row.msgSubType);
        node.setAuthorLogin(ChannelsReadSupport.officialLogin(c, officialLogins, row.login));
        node.setAuthorBlockchainName(row.bchName);
        node.setLineStep(row.thisLineNumber);
        node.setTargetBlockchainName(row.toBchName);
        node.setTargetBlockNumber(row.toBlockNumber);
        node.setTargetBlockHash(ChannelsReadSupport.toHex(row.toBlockHash));

        ChannelsReadSupport.TextInfo base = ChannelsReadSupport.parseTextAndTime(row.blockBytes);
        node.setCreatedAtMs(base.createdAtMs);

        List<Net_GetChannelMessages_Response.VersionItem> versions = new ArrayList<>();
        Net_GetChannelMessages_Response.VersionItem first = new Net_GetChannelMessages_Response.VersionItem();
        first.setVersionIndex(1);
        first.setBlockNumber(row.blockNumber);
        first.setBlockHash(ChannelsReadSupport.toHex(row.blockHash));
        first.setText(base.text);
        first.setAttachmentMetadataValid(base.attachmentMetadataValid);
        first.setCreatedAtMs(base.createdAtMs);
        ChannelsReadSupport.setStorageInfo(first, row.dataItemId, row.arweavePublishPending, row.arweavePublishedAtMs, row.blockBytes);
        node.setArweaveDataItemId(first.getArweaveDataItemId());
        node.setArweavePublishPending(first.getArweavePublishPending());
        node.setArweavePublishedAtMs(first.getArweavePublishedAtMs());
        node.setSignedDataItemBytes(first.getSignedDataItemBytes());
        versions.add(first);

        if (row.msgSubType == MsgSubType.TEXT_REPLY
                || row.msgSubType == MsgSubType.TEXT_RATING
                || ChannelsReadSupport.supportsEditPostVersions(row.msgSubType)) {
            short editType = (row.msgSubType == MsgSubType.TEXT_REPLY || row.msgSubType == MsgSubType.TEXT_RATING)
                    ? MsgSubType.TEXT_EDIT_REPLY
                    : MsgSubType.TEXT_EDIT_POST;
            for (PostRow edit : findEdits(c, row.bchName, row.blockNumber, row.blockHash, editType)) {
                ChannelsReadSupport.TextInfo et = ChannelsReadSupport.parseTextAndTime(edit.blockBytes);
                Net_GetChannelMessages_Response.VersionItem v = new Net_GetChannelMessages_Response.VersionItem();
                v.setVersionIndex(versions.size() + 1);
                v.setBlockNumber(edit.blockNumber);
                v.setBlockHash(ChannelsReadSupport.toHex(edit.blockHash));
                v.setText(et.text);
                v.setAttachmentMetadataValid(et.attachmentMetadataValid);
                v.setCreatedAtMs(et.createdAtMs);
                ChannelsReadSupport.setStorageInfo(v, edit.dataItemId, edit.arweavePublishPending, edit.arweavePublishedAtMs, edit.blockBytes);
                versions.add(v);
            }
        }

        node.setVersions(versions);
        node.setVersionsTotal(versions.size());
        node.setAttachmentMetadataValid(first.isAttachmentMetadataValid());
        node.setText(versions.get(versions.size() - 1).getText());

        int[] stats = ChannelsReadSupport.loadStats(c, row.bchName, row.blockNumber, row.blockHash);
        node.setLikesCount(stats[0]);
        node.setPrimaryLikesCount(stats[3]);
        node.setShiningLikesCount(stats[4]);
        node.setRepliesCount(stats[1]);
        node.setRatingsCount(stats[2]);
        try (PreparedStatement support = c.prepareStatement("""
                SELECT COALESCE(SUM(amount_star_cents),0) FROM solana_support_content_totals
                WHERE target_type=2 AND message_block_number=? AND message_block_hash=?
                """)) {
            support.setInt(1, row.blockNumber);
            support.setString(2, ChannelsReadSupport.toHex(row.blockHash));
            try (ResultSet rs = support.executeQuery()) {
                if (rs.next()) node.setSupportStarCents(rs.getBigDecimal(1).toBigIntegerExact().toString());
            }
        }
        node.setLikedByMe(ChannelsReadSupport.isLikedByLogin(c, viewerLogin, row.bchName, row.blockNumber, row.blockHash));
        if (row.lineCode != null && row.lineCode >= 0) {
            Net_GetMessageThread_Response.ChannelInfo ci = new Net_GetMessageThread_Response.ChannelInfo();
            ci.setOwnerBlockchainName(row.bchName);
            Net_GetChannelMessages_Response.BlockRef root = new Net_GetChannelMessages_Response.BlockRef();
            root.setBlockNumber(row.lineCode);
            root.setBlockHash(null);
            ci.setChannelRoot(root);
            node.setChannelInfo(ci);
        }

        return node;
    }

    private List<PostRow> findEdits(Connection c, String bch, int targetBlock, byte[] targetHash, int subType) throws Exception {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_login,to_bch_name,to_block_number,to_block_hash,line_code,msg_sub_type,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=1 AND msg_sub_type=?
              AND to_block_number=? AND to_block_hash=?
              AND fork_number=shine_active_fork(login,block_number)
            ORDER BY block_number ASC
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String login=ChannelsReadSupport.loginFromChainName(bch);
            ps.setString(1, login);
            ps.setInt(2, subType);
            ps.setInt(3, targetBlock);
            ps.setBytes(4, targetHash);
            try (ResultSet rs = ps.executeQuery()) {
                List<PostRow> out = new ArrayList<>();
                while (rs.next()) out.add(mapRow(rs));
                return out;
            }
        }
    }

    private static final class PostRow {
        String login;
        String bchName;
        int blockNumber;
        byte[] blockHash;
        byte[] blockBytes;
        byte[] dataItemId;
        boolean arweavePublishPending;
        Long arweavePublishedAtMs;
        String toLogin;
        String toBchName;
        Integer toBlockNumber;
        byte[] toBlockHash;
        Integer lineCode;
        int msgSubType;
        Integer thisLineNumber;
    }
}
