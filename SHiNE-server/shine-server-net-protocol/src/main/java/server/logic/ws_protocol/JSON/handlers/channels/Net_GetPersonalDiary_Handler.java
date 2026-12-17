package server.logic.ws_protocol.JSON.handlers.channels;

import blockchain.BchBlockEntry;
import blockchain.body.StatusActionBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Response;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetPersonalDiary_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class Net_GetPersonalDiary_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetPersonalDiary_Handler.class);
    private static final String DIARY_CHANNEL_NAME = "diary";
    private static final String DIARY_DISPLAY_NAME = "Личный дневник";
    private static final String DIARY_DESCRIPTION = "История ваших действий по упражнениям, услугам и курсам";

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetPersonalDiary_Request req = (Net_GetPersonalDiary_Request) baseRequest;
        String requestedLogin = String.valueOf(req.getLogin() == null ? "" : req.getLogin()).trim();
        if (requestedLogin.isBlank() && (ctx == null || ctx.getLogin() == null || ctx.getLogin().isBlank())) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "bad_fields", "Некорректные поля: login");
        }

        int limit = req.getLimit() == null ? 200 : req.getLimit();
        if (limit <= 0 || limit > 1000) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "limit_too_large", "Некорректный limit");
        }
        boolean asc = req.getSort() == null || !"desc".equalsIgnoreCase(req.getSort());

        try (Connection c = DbController.getInstance().getConnection()) {
            String viewerLogin = ctx != null ? String.valueOf(ctx.getLogin() == null ? "" : ctx.getLogin()).trim() : "";
            String canonicalLogin = !viewerLogin.isBlank()
                    ? viewerLogin
                    : ChannelsReadSupport.canonicalLogin(c, requestedLogin);
            if (canonicalLogin == null || canonicalLogin.isBlank()) {
                return NetExceptionResponseFactory.error(req, 404, "user_not_found", "Пользователь не найден");
            }
            if (!viewerLogin.isBlank() && !viewerLogin.equalsIgnoreCase(canonicalLogin)) {
                return NetExceptionResponseFactory.error(req, 403, "forbidden", "Личный дневник доступен только владельцу");
            }

            String ownerBch = loadPrimaryBlockchainName(c, canonicalLogin);
            if (ownerBch == null || ownerBch.isBlank()) {
                return NetExceptionResponseFactory.error(req, 404, "blockchain_not_found", "Не найден blockchain пользователя");
            }

            Net_GetChannelMessages_Response resp = new Net_GetChannelMessages_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);

            Net_GetChannelMessages_Response.Channel channel = new Net_GetChannelMessages_Response.Channel();
            channel.setOwnerLogin(canonicalLogin);
            channel.setOwnerBlockchainName(ownerBch);
            channel.setChannelName(DIARY_CHANNEL_NAME);
            channel.setDisplayName(DIARY_DISPLAY_NAME);
            channel.setChannelDescription(DIARY_DESCRIPTION);
            channel.setChannelTypeCode(900);
            channel.setChannelTypeVersion(1);
            Net_GetChannelMessages_Response.BlockRef rootRef = new Net_GetChannelMessages_Response.BlockRef();
            rootRef.setBlockNumber(0);
            rootRef.setBlockHash(ChannelsReadSupport.toHex(new byte[32]));
            channel.setChannelRoot(rootRef);
            resp.setChannel(channel);
            resp.setMetaEvents(new ArrayList<>());

            List<Net_GetChannelMessages_Response.MessageItem> items = loadDiaryItems(c, canonicalLogin, limit, asc);
            resp.setMessages(items);
            return resp;
        } catch (Exception e) {
            log.error("GetPersonalDiary failed", e);
            return NetExceptionResponseFactory.error(req, WireCodes.Status.INTERNAL_ERROR, "internal_error", "Внутренняя ошибка сервера");
        }
    }

    private String loadPrimaryBlockchainName(Connection c, String canonicalLogin) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT blockchain_name
                FROM user_identity_current
                WHERE LOWER(login)=LOWER(?)
                LIMIT 1
                """)) {
            ps.setString(1, canonicalLogin);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("blockchain_name") : null;
            }
        }
    }

    private List<Net_GetChannelMessages_Response.MessageItem> loadDiaryItems(Connection c, String canonicalLogin, int limit, boolean asc) throws Exception {
        String order = asc ? "ASC" : "DESC";
        List<Net_GetChannelMessages_Response.MessageItem> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT login, bch_name, block_number, block_hash, block_bytes, msg_sub_type,
                       to_login, to_bch_name, to_block_number, to_block_hash
                FROM blocks
                WHERE login = ? AND msg_type = ?
                ORDER BY block_number
                """ + order + " LIMIT ?")) {
            ps.setString(1, canonicalLogin);
            ps.setInt(2, ChannelsReadSupport.MSG_TYPE_STATUS_ACTION);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    byte[] blockBytes = rs.getBytes("block_bytes");
                    BchBlockEntry entry = BchBlockEntry.fromCoreContent(blockBytes);
                    if (!(entry.body instanceof StatusActionBody statusBody)) continue;

                    Net_GetChannelMessages_Response.MessageItem item = new Net_GetChannelMessages_Response.MessageItem();
                    Net_GetChannelMessages_Response.BlockRef ref = new Net_GetChannelMessages_Response.BlockRef();
                    ref.setBlockNumber(rs.getInt("block_number"));
                    ref.setBlockHash(ChannelsReadSupport.toHex(rs.getBytes("block_hash")));
                    item.setMessageRef(ref);
                    item.setMsgSubType(rs.getInt("msg_sub_type"));
                    item.setAuthorLogin(rs.getString("login"));
                    item.setAuthorBlockchainName(rs.getString("bch_name"));
                    item.setCreatedAtMs(entry.timestamp * 1000L);
                    item.setLikesCount(0);
                    item.setLikedByMe(false);
                    item.setRepliesCount(0);
                    item.setRatingsCount(0);
                    item.setTargetBlockchainName(rs.getString("to_bch_name"));
                    item.setTargetBlockNumber((Integer) rs.getObject("to_block_number"));
                    item.setTargetBlockHash(ChannelsReadSupport.toHex(rs.getBytes("to_block_hash")));

                    List<Net_GetChannelMessages_Response.VersionItem> versions = loadVersionsForDiaryItem(
                            c,
                            rs.getString("bch_name"),
                            rs.getInt("block_number"),
                            rs.getBytes("block_hash"),
                            statusBody.message == null ? "" : statusBody.message,
                            entry.timestamp * 1000L
                    );
                    item.setVersions(versions);
                    item.setVersionsTotal(versions.size());
                    item.setText(versions.get(versions.size() - 1).getText());

                    fillTargetDetails(c, item, rs.getString("to_login"),
                            (Integer) rs.getObject("to_block_number"), rs.getBytes("to_block_hash"));
                    out.add(item);
                }
            }
        }
        return out;
    }

    private List<Net_GetChannelMessages_Response.VersionItem> loadVersionsForDiaryItem(Connection c,
                                                                                      String ownerBch,
                                                                                      int originalBlockNumber,
                                                                                      byte[] originalBlockHash,
                                                                                      String originalText,
                                                                                      long originalCreatedAtMs) throws Exception {
        List<Net_GetChannelMessages_Response.VersionItem> versions = new ArrayList<>();

        Net_GetChannelMessages_Response.VersionItem first = new Net_GetChannelMessages_Response.VersionItem();
        first.setVersionIndex(1);
        first.setBlockNumber(originalBlockNumber);
        first.setBlockHash(ChannelsReadSupport.toHex(originalBlockHash));
        first.setText(originalText == null ? "" : originalText);
        first.setCreatedAtMs(originalCreatedAtMs);
        versions.add(first);

        try (PreparedStatement ps = c.prepareStatement("""
                SELECT block_number, block_hash, block_bytes
                FROM blocks
                WHERE LOWER(login)=LOWER(?)
                  AND msg_type = ?
                  AND msg_sub_type = ?
                  AND to_block_number = ?
                  AND to_block_hash = ?
                  AND fork_number=shine_active_fork(login,block_number)
                ORDER BY block_number ASC
                """)) {
            ps.setString(1, ChannelsReadSupport.loginFromChainName(ownerBch));
            ps.setInt(2, ChannelsReadSupport.MSG_TYPE_TEXT);
            ps.setInt(3, shine.db.MsgSubType.TEXT_EDIT_REPLY);
            ps.setInt(4, originalBlockNumber);
            ps.setBytes(5, originalBlockHash);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ChannelsReadSupport.TextInfo editText = ChannelsReadSupport.parseTextAndTime(rs.getBytes("block_bytes"));
                    Net_GetChannelMessages_Response.VersionItem item = new Net_GetChannelMessages_Response.VersionItem();
                    item.setVersionIndex(versions.size() + 1);
                    item.setBlockNumber(rs.getInt("block_number"));
                    item.setBlockHash(ChannelsReadSupport.toHex(rs.getBytes("block_hash")));
                    item.setText(editText.text);
                    item.setCreatedAtMs(editText.createdAtMs);
                    versions.add(item);
                }
            }
        }

        return versions;
    }

    private void fillTargetDetails(Connection c,
                                   Net_GetChannelMessages_Response.MessageItem item,
                                   String targetLogin,
                                   Integer targetBlockNumber,
                                   byte[] targetHash) throws Exception {
        if (targetLogin == null || targetLogin.isBlank() || targetBlockNumber == null || targetHash == null || targetHash.length != 32) {
            return;
        }
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT login, bch_name, block_number, block_hash, block_bytes, msg_sub_type,
                       to_login, to_bch_name, to_block_number, to_block_hash
                FROM blocks
                WHERE LOWER(login) = LOWER(?) AND block_number = ? AND block_hash = ?
                ORDER BY fork_number DESC
                LIMIT 1
                """)) {
            ps.setString(1, targetLogin);
            ps.setInt(2, targetBlockNumber);
            ps.setBytes(3, targetHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                item.setTargetMsgSubType(rs.getInt("msg_sub_type"));
                item.setTargetAuthorLogin(rs.getString("login"));
                item.setTargetAuthorBlockchainName(rs.getString("bch_name"));
                ChannelsReadSupport.TextInfo textInfo = ChannelsReadSupport.parseTextAndTime(rs.getBytes("block_bytes"));
                item.setTargetText(textInfo.text);
                item.setTargetCreatedAtMs(textInfo.createdAtMs);
            }
        }
    }
}
