package server.logic.ws_protocol.JSON.handlers.channels;

import blockchain.BchBlockEntry;
import blockchain.body.BodyRecord;
import blockchain.body.CreateChannelBody;
import blockchain.body.TextLineBody;
import blockchain.body.TextReplyBody;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetChannelMessages_Response;
import shine.db.channels.ChannelNameRules;
import shine.db.MsgSubType;
import shine.db.sql.CurrentUsersSql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;

final class ChannelsReadSupport {
    static final int MSG_TYPE_TEXT = 1;
    static final int MSG_TYPE_REACTION = 2;
    static final int MSG_TYPE_TECH = 0;
    static final int MSG_TYPE_STATUS_ACTION = 5;
    static final String STORIES_CHANNEL_NAME = "stories";
    static final String COMMAND_ADD = "add";
    static final String COMMAND_REMOVE = "remove";

    private ChannelsReadSupport() {}

    static String canonicalLogin(Connection c, String anyCaseLogin) throws SQLException {
        String sql = ("SELECT login FROM " + CurrentUsersSql.usersSubquery("su")
                + " WHERE LOWER(login) = LOWER(?) LIMIT 1");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, anyCaseLogin);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("login") : null;
            }
        }
    }

    // Пользовательское отображение — из реестра, не из normalized blocks.login.
    // Кэш ограничен временем одного ответа и не требует дополнительных запросов на каждый пост.
    static String officialLogin(Connection c, Map<String, String> cache, String raw) throws SQLException {
        if (raw == null || raw.isBlank()) return raw;
        String key = raw.trim().toLowerCase(Locale.ROOT);
        String value = cache.get(key);
        if (value != null) return value;
        value = canonicalLogin(c, raw);
        if (value == null || value.isBlank()) value = raw;
        cache.put(key, value);
        return value;
    }

    static byte[] publicationsRootHash(Connection c, String ownerBch) throws SQLException {
        byte[] hash = shine.db.dao.CanonicalChainResolver.getInstance().getHash(c, ownerBch, 0);
        return hash == null ? new byte[32] : hash;
    }

    static ChannelMeta detectChannelMeta(Connection c, String ownerBch, int rootNumber) throws SQLException {
        ChannelMeta meta = new ChannelMeta();
        meta.channelTypeVersion = CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT & 0xFFFF;

        if (rootNumber == 0) {
            meta.channelName = STORIES_CHANNEL_NAME;
            meta.displayName = STORIES_CHANNEL_NAME;
            meta.channelDescription = "";
            meta.channelTypeCode = CreateChannelBody.CHANNEL_TYPE_STORIES & 0xFFFF;
            String ownerLogin = loginFromChainName(ownerBch);
            meta.displayName = ownerLogin;
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT first_name,last_name,ava_ar,updated_at_ms FROM user_profile_state WHERE LOWER(login)=LOWER(?) LIMIT 1
                    """)) {
                ps.setString(1, ownerLogin);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String name = (rs.getString("first_name") + " " + rs.getString("last_name")).trim();
                        if (!name.isBlank()) meta.displayName = name;
                        var avatar = server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser.parse(rs.getString("ava_ar"));
                        meta.avaAr = avatar.ar();
                        meta.avaPr = avatar.pr();
                        meta.avaSize = avatar.size();
                        meta.metaUpdatedAtMs = rs.getLong("updated_at_ms");
                    }
                }
            }
            return meta;
        }

        String stateSql = """
            SELECT slug, display_name, channel_description, channel_type_code, channel_type_version,
                   created_at_ms, ava_ar, ava_pr, ava_size, meta_updated_at_ms, is_deleted, deleted_at_ms, deleted_block_number
            FROM channel_names_state
            WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(stateSql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, rootNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    meta.channelName = rs.getString("slug");
                    meta.displayName = rs.getString("display_name");
                    meta.channelDescription = String.valueOf(rs.getString("channel_description") == null ? "" : rs.getString("channel_description"));
                    meta.channelTypeCode = rs.getInt("channel_type_code");
                    meta.channelTypeVersion = rs.getInt("channel_type_version");
                    meta.createdAtMs = rs.getLong("created_at_ms");
                    meta.avaAr = String.valueOf(rs.getString("ava_ar") == null ? "" : rs.getString("ava_ar"));
                    meta.avaPr = String.valueOf(rs.getString("ava_pr") == null ? "" : rs.getString("ava_pr"));
                    meta.avaSize = rs.getLong("ava_size");
                    meta.metaUpdatedAtMs = rs.getLong("meta_updated_at_ms");
                    meta.deleted = rs.getBoolean("is_deleted");
                    meta.deletedAtMs = rs.getLong("deleted_at_ms");
                    meta.deletedBlockNumber = (Integer) rs.getObject("deleted_block_number");
                    return meta;
                }
            }
        } catch (SQLException ignored) {
            // fallback ниже для окружений до миграции.
        }

        String sql = """
            SELECT block_bytes FROM blocks
            WHERE LOWER(login)=LOWER(?) AND block_number=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String ownerLogin=loginFromChainName(ownerBch);
            ps.setString(1, ownerLogin);
            ps.setInt(2, rootNumber);
            ps.setString(3, ownerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    meta.channelName = null;
                    meta.channelDescription = "";
                    meta.channelTypeCode = CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF;
                    return meta;
                }
                byte[] bytes = rs.getBytes("block_bytes");
                BchBlockEntry e = BchBlockEntry.fromCoreContent(bytes);
                BodyRecord body = e.body;
                if (body instanceof CreateChannelBody ccb) {
                    meta.channelName = ccb.channelName;
                    meta.displayName = ccb.channelName;
                    meta.channelDescription = ccb.channelDescription == null ? "" : ccb.channelDescription;
                    meta.channelTypeCode = Short.toUnsignedInt(ccb.channelTypeCode);
                    meta.channelTypeVersion = Short.toUnsignedInt(ccb.channelTypeVersion);
                    if (meta.channelTypeCode == (CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF)) {
                        ChannelMetaTextParser.Parsed parsedMeta = ChannelMetaTextParser.parseStrict(meta.channelDescription, meta.channelName);
                        meta.displayName = parsedMeta.title();
                        meta.channelDescription = parsedMeta.description();
                        meta.avaAr = parsedMeta.avaAr();
                        meta.avaPr = parsedMeta.avaPr();
                        meta.avaSize = parsedMeta.avaSize();
                        meta.createdAtMs = e.timestamp * 1000L;
                        meta.metaUpdatedAtMs = e.timestamp * 1000L;
                    }
                } else {
                    meta.channelName = null;
                    meta.displayName = null;
                    meta.channelDescription = "";
                    meta.channelTypeCode = CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF;
                }
                return meta;
            } catch (Exception ignored) {
                meta.channelName = null;
                meta.displayName = null;
                meta.channelDescription = "";
                meta.channelTypeCode = CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF;
                return meta;
            }
        }
    }

    static int countPosts(Connection c, String ownerBch, int lineCode) throws SQLException {
        String sql = """
            SELECT COUNT(*) AS cnt FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type IN (?, ?, ?, ?, ?, ?) AND line_code=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String login=loginFromChainName(ownerBch); ps.setString(1,login); ps.setInt(2,MSG_TYPE_TEXT); ps.setInt(3,MsgSubType.TEXT_POST); ps.setInt(4,MsgSubType.TEXT_REPOST); ps.setInt(5,MsgSubType.TEXT_ENTRYPOINT); ps.setInt(6,MsgSubType.TEXT_EXERCISE); ps.setInt(7,MsgSubType.TEXT_SERVICE); ps.setInt(8,MsgSubType.TEXT_COURSE); ps.setInt(9,lineCode); ps.setString(10,login);
            try(ResultSet rs=ps.executeQuery()){return rs.next()?rs.getInt("cnt"):0;}
        }
    }

    static int countUnreadMessages(Connection c, String viewerLogin, String ownerBch, String channelName, int messagesCount) throws SQLException {
        if (viewerLogin == null || viewerLogin.isBlank() || ownerBch == null || ownerBch.isBlank()
                || channelName == null || channelName.isBlank()) return 0;
        long unread = shine.db.dao.ChannelReadStateDAO.getInstance()
                .getUnreadCount(c, viewerLogin, ownerBch, channelName);
        return unread > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0L, unread);
    }

    static PostBlock loadLastPost(Connection c, String ownerBch, int lineCode) throws SQLException {
        String sql="""
            SELECT login,bch_name,block_number,block_hash,block_bytes,this_line_number FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type IN (?, ?, ?, ?, ?, ?) AND line_code=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number DESC LIMIT 1
            """;
        try(PreparedStatement ps=c.prepareStatement(sql)){String login=loginFromChainName(ownerBch);ps.setString(1,login);ps.setInt(2,MSG_TYPE_TEXT);ps.setInt(3,MsgSubType.TEXT_POST);ps.setInt(4,MsgSubType.TEXT_REPOST);ps.setInt(5,MsgSubType.TEXT_ENTRYPOINT);ps.setInt(6,MsgSubType.TEXT_EXERCISE);ps.setInt(7,MsgSubType.TEXT_SERVICE);ps.setInt(8,MsgSubType.TEXT_COURSE);ps.setInt(9,lineCode);ps.setString(10,login);try(ResultSet rs=ps.executeQuery()){if(!rs.next())return null;PostBlock pb=new PostBlock();pb.login=rs.getString("login");pb.bchName=rs.getString("bch_name");pb.blockNumber=rs.getInt("block_number");pb.blockHash=rs.getBytes("block_hash");pb.blockBytes=rs.getBytes("block_bytes");return pb;}}
    }

    static PostBlock loadLastVersion(Connection c, String ownerBch, int originalBlockNumber, byte[] originalHash) throws SQLException {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type=?
              AND to_block_number=? AND to_block_hash=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number DESC
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, MSG_TYPE_TEXT);
            ps.setInt(3, MsgSubType.TEXT_EDIT_POST);
            ps.setInt(4, originalBlockNumber);
            ps.setBytes(5, originalHash);
            ps.setString(6, loginFromChainName(ownerBch));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                PostBlock pb = new PostBlock();
                pb.login = rs.getString("login");
                pb.bchName = rs.getString("bch_name");
                pb.blockNumber = rs.getInt("block_number");
                pb.blockHash = rs.getBytes("block_hash");
                pb.blockBytes = rs.getBytes("block_bytes");
                return pb;
            }
        }
    }

    static TextInfo parseTextAndTime(byte[] blockBytes) {
        try {
            BchBlockEntry e = BchBlockEntry.fromCoreContent(blockBytes);
            TextInfo ti = new TextInfo();
            ti.createdAtMs = e.timestamp * 1000L;
            if (e.body instanceof TextLineBody tlb) {
                ti.text = tlb.message;
            } else if (e.body instanceof TextReplyBody trb) {
                ti.text = trb.message;
            } else if (e.body instanceof blockchain.body.TextRatingBody trb) {
                ti.text = trb.message;
            } else if (e.body instanceof blockchain.body.StatusActionBody sab) {
                ti.text = sab.message;
            }
            ti.attachmentMetadataValid = AttachmentMarkerValidator.validateLeadingV2Markers(ti.text);
            return ti;
        } catch (Exception ex) {
            return new TextInfo();
        }
    }

    static List<PostBlock> channelPosts(Connection c, String ownerBch, int lineCode, int limit, boolean asc) throws SQLException {
        return channelPosts(c, ownerBch, lineCode, limit, asc, 0);
    }

    static List<PostBlock> channelPosts(Connection c, String ownerBch, int lineCode, int limit, boolean asc, int offset) throws SQLException {
        String order = asc ? "ASC" : "DESC";
        boolean bounded = limit > 0;
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms,to_bch_name,to_block_number,to_block_hash,msg_sub_type,this_line_number,
                   (SELECT COALESCE(SUM(amount_star_cents),0) FROM solana_support_content_totals st WHERE st.target_type=2 AND st.message_block_number=blocks.block_number AND st.message_block_hash=encode(blocks.block_hash,'hex')) AS support_star_cents
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type IN (?, ?, ?, ?, ?, ?) AND line_code=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number
            """ + order + (bounded ? " LIMIT ? OFFSET ?" : "");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, MSG_TYPE_TEXT);
            ps.setInt(3, MsgSubType.TEXT_POST);
            ps.setInt(4, MsgSubType.TEXT_REPOST);
            ps.setInt(5, MsgSubType.TEXT_ENTRYPOINT);
            ps.setInt(6, MsgSubType.TEXT_EXERCISE);
            ps.setInt(7, MsgSubType.TEXT_SERVICE);
            ps.setInt(8, MsgSubType.TEXT_COURSE);
            ps.setInt(9, lineCode);
            ps.setString(10, loginFromChainName(ownerBch));
            if (bounded) { ps.setInt(11, limit); ps.setInt(12, offset); }
            try (ResultSet rs = ps.executeQuery()) {
                List<PostBlock> out = new ArrayList<>();
                while (rs.next()) {
                    PostBlock pb = new PostBlock();
                    pb.login = rs.getString("login");
                    pb.bchName = rs.getString("bch_name");
                    pb.blockNumber = rs.getInt("block_number");
                    pb.blockHash = rs.getBytes("block_hash");
                    pb.blockBytes = rs.getBytes("block_bytes");
                    pb.dataItemId = rs.getBytes("data_item_id");
                    pb.arweavePublishPending = rs.getBoolean("arweave_publish_pending");
                    pb.arweavePublishedAtMs = (Long) rs.getObject("arweave_published_at_ms");
                    pb.supportStarCents = rs.getBigDecimal("support_star_cents").toBigIntegerExact().toString();
                    pb.toBchName = rs.getString("to_bch_name");
                    pb.toBlockNumber = (Integer) rs.getObject("to_block_number");
                    pb.toBlockHash = rs.getBytes("to_block_hash");
                    pb.msgSubType = rs.getInt("msg_sub_type");
                    pb.thisLineNumber = (Integer) rs.getObject("this_line_number");
                    out.add(pb);
                }
                return out;
            }
        }
    }

    static List<PostBlock> mergeSortedByTime(List<PostBlock> source) {
        List<PostBlock> out = new ArrayList<>(source);
        out.sort(Comparator
                .comparingLong((PostBlock pb) -> parseTextAndTime(pb.blockBytes).createdAtMs)
                .thenComparing(pb -> String.valueOf(pb.bchName))
                .thenComparingInt(pb -> pb.blockNumber));
        return out;
    }

    static List<PostBlock> versionsForPost(Connection c, String ownerBch, int originalBlock, byte[] originalHash) throws SQLException {
        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,data_item_id,arweave_publish_pending,arweave_published_at_ms
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type=?
              AND to_block_number=? AND to_block_hash=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number ASC
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, MSG_TYPE_TEXT);
            ps.setInt(3, MsgSubType.TEXT_EDIT_POST);
            ps.setInt(4, originalBlock);
            ps.setBytes(5, originalHash);
            ps.setString(6, loginFromChainName(ownerBch));
            try (ResultSet rs = ps.executeQuery()) {
                List<PostBlock> out = new ArrayList<>();
                while (rs.next()) {
                    PostBlock pb = new PostBlock();
                    pb.login = rs.getString("login");
                    pb.bchName = rs.getString("bch_name");
                    pb.blockNumber = rs.getInt("block_number");
                    pb.blockHash = rs.getBytes("block_hash");
                    pb.blockBytes = rs.getBytes("block_bytes");
                    pb.dataItemId = rs.getBytes("data_item_id");
                    pb.arweavePublishPending = rs.getBoolean("arweave_publish_pending");
                    pb.arweavePublishedAtMs = (Long) rs.getObject("arweave_published_at_ms");
                    out.add(pb);
                }
                return out;
            }
        }
    }

    static int[] loadStats(Connection c, String bch, int blockNumber, byte[] blockHash) throws SQLException {
        String sql = "SELECT likes_count,primary_likes_count,shining_likes_count,replies_count FROM message_stats WHERE LOWER(to_login)=LOWER(?) AND to_block_number=? AND to_block_hash=? LIMIT 1";
        int likesCount = 0;
        int primaryLikesCount = 0;
        int shiningLikesCount = 0;
        int repliesCount = 0;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromChainName(bch));
            ps.setInt(2, blockNumber);
            ps.setBytes(3, blockHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    likesCount = rs.getInt("likes_count");
                    primaryLikesCount = rs.getInt("primary_likes_count");
                    shiningLikesCount = rs.getInt("shining_likes_count");
                    repliesCount = rs.getInt("replies_count");
                }
            }
        }
        String ratingsSql = """
            SELECT COUNT(*)
            FROM blocks
            WHERE msg_type = ?
              AND msg_sub_type = ?
              AND LOWER(to_login) = LOWER(?)
              AND to_block_number = ?
              AND to_block_hash = ?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(blocks.login) LIMIT 1),block_number)
            """;
        int ratingsCount = 0;
        try (PreparedStatement ps = c.prepareStatement(ratingsSql)) {
            ps.setInt(1, MSG_TYPE_TEXT);
            ps.setInt(2, MsgSubType.TEXT_RATING);
            ps.setString(3, loginFromChainName(bch));
            ps.setInt(4, blockNumber);
            ps.setBytes(5, blockHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ratingsCount = rs.getInt(1);
                }
            }
        }
        return new int[] {likesCount, repliesCount, ratingsCount, primaryLikesCount, shiningLikesCount};
    }

    static String detectChannelDescription(Connection c, String ownerBch, int rootNumber) throws SQLException {
        if (rootNumber == 0) {
            return "";
        }

        // Preferred source: persisted state (fast path, works for CreateChannelBody v2).
        String stateSql = """
            SELECT channel_description
            FROM channel_names_state
            WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(stateSql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, rootNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String saved = String.valueOf(rs.getString("channel_description") == null ? "" : rs.getString("channel_description"));
                    return saved;
                }
            }
        } catch (SQLException ignored) {
            // keep compatibility for environments where table schema is older/corrupted
        }

        // Fallback: parse root block directly.
        String sql = """
            SELECT block_bytes FROM blocks
            WHERE LOWER(login)=LOWER(?) AND block_number=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String ownerLogin=loginFromChainName(ownerBch);
            ps.setString(1, ownerLogin);
            ps.setInt(2, rootNumber);
            ps.setString(3, ownerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return "";
                byte[] bytes = rs.getBytes("block_bytes");
                BchBlockEntry e = BchBlockEntry.fromCoreContent(bytes);
                BodyRecord body = e.body;
                if (body instanceof CreateChannelBody ccb) {
                    return ccb.channelDescription == null ? "" : ccb.channelDescription;
                }
                return "";
            } catch (Exception ignored) {
                return "";
            }
        }
    }

    static Integer detectChannelTypeCode(Connection c, String ownerBch, int rootNumber) throws SQLException {
        if (rootNumber == 0) return CreateChannelBody.CHANNEL_TYPE_STORIES & 0xFFFF;

        String stateSql = """
            SELECT channel_type_code
            FROM channel_names_state
            WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(stateSql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, rootNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("channel_type_code");
            }
        } catch (SQLException ignored) {
            // fallback below
        }

        ChannelMeta meta = detectChannelMeta(c, ownerBch, rootNumber);
        return meta.channelTypeCode;
    }

    static Integer detectChannelTypeVersion(Connection c, String ownerBch, int rootNumber) throws SQLException {
        if (rootNumber == 0) return CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT & 0xFFFF;

        String stateSql = """
            SELECT channel_type_version
            FROM channel_names_state
            WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(stateSql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, rootNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("channel_type_version");
            }
        } catch (SQLException ignored) {
            // fallback below
        }

        ChannelMeta meta = detectChannelMeta(c, ownerBch, rootNumber);
        return meta.channelTypeVersion;
    }

    static List<MetaEvent> channelMetaEvents(Connection c, String ownerBch, int lineCode) throws SQLException {
        List<MetaEvent> out = new ArrayList<>();
        if (lineCode <= 0) return out;
        ChannelMeta base = detectChannelMeta(c, ownerBch, lineCode);
        String rootSql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type=? AND block_number=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(rootSql)) {
            String ownerLogin=loginFromChainName(ownerBch);
            ps.setString(1, ownerLogin);
            ps.setInt(2, MSG_TYPE_TECH);
            ps.setInt(3, 1);
            ps.setInt(4, lineCode);
            ps.setString(5, ownerLogin);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    MetaEvent event = new MetaEvent();
                    event.kind = "created";
                    event.login = rs.getString("login");
                    event.bchName = rs.getString("bch_name");
                    event.blockNumber = rs.getInt("block_number");
                    event.blockHash = rs.getBytes("block_hash");
                    event.lineStep = null;
                    try {
                        BchBlockEntry entry = BchBlockEntry.fromCoreContent(rs.getBytes("block_bytes"));
                        event.createdAtMs = entry.timestamp * 1000L;
                        if (entry.body instanceof CreateChannelBody ccb) {
                            event.title = ccb.channelName;
                            event.description = ccb.channelDescription == null ? "" : ccb.channelDescription;
                            if (Short.toUnsignedInt(ccb.channelTypeCode) == (CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF)) {
                                ChannelMetaTextParser.Parsed parsedMeta = ChannelMetaTextParser.parseStrict(event.description, ccb.channelName);
                                event.title = parsedMeta.title();
                                event.description = parsedMeta.description();
                                event.avaAr = parsedMeta.avaAr();
                                event.avaPr = parsedMeta.avaPr();
                                event.avaSize = parsedMeta.avaSize();
                            }
                        }
                    } catch (Exception ignored) {
                        event.createdAtMs = 0L;
                    }
                    if (event.title == null || event.title.isBlank()) {
                        event.title = base.displayName == null || base.displayName.isBlank() ? base.channelName : base.displayName;
                    }
                    if (event.description == null) event.description = "";
                    if (event.avaAr == null) event.avaAr = "";
                    if (event.avaPr == null) event.avaPr = "";
                    out.add(event);
                }
            }
        }

        String sql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type=? AND line_code=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number ASC
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, MSG_TYPE_TEXT);
            ps.setInt(3, MsgSubType.TEXT_CHANNEL_META);
            ps.setInt(4, lineCode);
            ps.setString(5, loginFromChainName(ownerBch));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    byte[] bytes = rs.getBytes("block_bytes");
                    TextInfo info = parseTextAndTime(bytes);
                    try {
                        ChannelMetaTextParser.Parsed parsed = ChannelMetaTextParser.parseStrict(info.text, base.channelName);
                        MetaEvent event = new MetaEvent();
                        event.kind = "profile_updated";
                        event.login = rs.getString("login");
                        event.bchName = rs.getString("bch_name");
                        event.blockNumber = rs.getInt("block_number");
                        event.blockHash = rs.getBytes("block_hash");
                        event.lineStep = (Integer) rs.getObject("this_line_number");
                        event.createdAtMs = info.createdAtMs;
                        event.title = parsed.title();
                        event.description = parsed.description();
                        event.avaAr = parsed.avaAr();
                        event.avaPr = parsed.avaPr();
                        event.avaSize = parsed.avaSize();
                        out.add(event);
                    } catch (Exception ignored) {
                        // Невалидный meta-блок не участвует в системной истории UI.
                    }
                }
            }
        }

        String deleteSql = """
            SELECT login,bch_name,block_number,block_hash,block_bytes,this_line_number
            FROM blocks
            WHERE LOWER(login)=LOWER(?) AND msg_type=? AND msg_sub_type=? AND line_code=?
              AND fork_number=shine_canonical_fork(login,(SELECT substring(blockchain_name from '([0-9]{3})$')::INTEGER FROM user_identity_current WHERE LOWER(login)=LOWER(?) LIMIT 1),block_number)
            ORDER BY block_number ASC
            """;
        try (PreparedStatement ps = c.prepareStatement(deleteSql)) {
            ps.setString(1, loginFromChainName(ownerBch));
            ps.setInt(2, MSG_TYPE_TEXT);
            ps.setInt(3, MsgSubType.TEXT_CHANNEL_DELETE);
            ps.setInt(4, lineCode);
            ps.setString(5, loginFromChainName(ownerBch));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MetaEvent event = new MetaEvent();
                    event.kind = "deleted";
                    event.login = rs.getString("login");
                    event.bchName = rs.getString("bch_name");
                    event.blockNumber = rs.getInt("block_number");
                    event.blockHash = rs.getBytes("block_hash");
                    event.lineStep = (Integer) rs.getObject("this_line_number");
                    try { event.createdAtMs = BchBlockEntry.fromCoreContent(rs.getBytes("block_bytes")).timestamp * 1000L; }
                    catch (Exception ignored) { event.createdAtMs = 0L; }
                    out.add(event);
                }
            }
        }
        out.sort(Comparator.comparingLong((MetaEvent e) -> e.createdAtMs).thenComparingInt(e -> e.blockNumber));
        return out;
    }

    static PairChannelSelector findPersonalPairChannel(Connection c, String ownerLogin, String partnerLogin) throws SQLException {
        if (ownerLogin == null || ownerLogin.isBlank() || partnerLogin == null || partnerLogin.isBlank()) return null;

        String canonicalPartner = canonicalLogin(c, partnerLogin);
        if (canonicalPartner == null || canonicalPartner.isBlank()) return null;

        String partnerBchSql = """
            SELECT blockchain_name
            FROM user_identity_current
            WHERE LOWER(login) = LOWER(?)
            LIMIT 1
            """;

        String partnerBch = null;
        try (PreparedStatement ps = c.prepareStatement(partnerBchSql)) {
            ps.setString(1, canonicalPartner);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) partnerBch = rs.getString("blockchain_name");
            }
        }
        if (partnerBch == null || partnerBch.isBlank()) return null;

        String ownerSlug;
        try {
            ownerSlug = ChannelNameRules.toCanonicalSlug(ownerLogin);
        } catch (Exception e) {
            ownerSlug = ownerLogin.trim().toLowerCase();
        }

        String rootSql = """
            SELECT channel_root_block_number
            FROM channel_names_state
            WHERE LOWER(owner_login)=LOWER(?)
              AND channel_type_code = ?
              AND slug = ?
            ORDER BY channel_root_block_number DESC
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(rootSql)) {
            ps.setString(1, canonicalPartner);
            ps.setInt(2, CreateChannelBody.CHANNEL_TYPE_PERSONAL & 0xFFFF);
            ps.setString(3, ownerSlug);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                PairChannelSelector out = new PairChannelSelector();
                out.ownerBlockchainName = partnerBch;
                out.channelRootBlockNumber = rs.getInt("channel_root_block_number");
                return out;
            }
        }
    }

    static boolean isLikedByLogin(Connection c, String login, String toBch, int toBlockNumber, byte[] toBlockHash) throws SQLException {
        if (login == null || login.isBlank() || toBch == null || toBch.isBlank() || toBlockHash == null || toBlockHash.length != 32) {
            return false;
        }
        String targetLogin = loginFromChainName(toBch);
        if (targetLogin == null || targetLogin.isBlank()) return false;
        String sql = """
            SELECT last_sub_type
            FROM reactions_state
            WHERE LOWER(from_login) = LOWER(?)
              AND reaction_type = 1
              AND LOWER(to_login) = LOWER(?)
              AND to_block_number = ?
              AND to_block_hash = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            ps.setString(2, targetLogin);
            ps.setInt(3, toBlockNumber);
            ps.setBytes(4, toBlockHash);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt("last_sub_type") == MsgSubType.REACTION_LIKE;
            }
        }
    }

    static byte[] hexToBytes(String s) {
        if (s == null) return null;
        String x = s.trim();
        if ((x.length() & 1) != 0) throw new IllegalArgumentException("hex length must be even");
        byte[] out = new byte[x.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(x.charAt(i * 2), 16);
            int lo = Character.digit(x.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad hex");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    static String toHex(byte[] bytes) {
        if (bytes == null) return null;
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    static boolean isChannelFeedSubType(int subType) {
        return subType == MsgSubType.TEXT_POST
                || subType == MsgSubType.TEXT_REPOST
                || subType == MsgSubType.TEXT_ENTRYPOINT
                || subType == MsgSubType.TEXT_EXERCISE
                || subType == MsgSubType.TEXT_SERVICE
                || subType == MsgSubType.TEXT_COURSE;
    }

    static boolean supportsEditPostVersions(int subType) {
        return subType == MsgSubType.TEXT_POST
                || subType == MsgSubType.TEXT_EXERCISE
                || subType == MsgSubType.TEXT_SERVICE
                || subType == MsgSubType.TEXT_COURSE;
    }

    static String dataItemIdBase64Url(byte[] bytes) {
        return bytes != null && bytes.length == 32
                ? java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) : null;
    }

    static void setStorageInfo(Net_GetChannelMessages_Response.VersionItem out, byte[] id, boolean pending, Long publishedAt, byte[] raw) {
        out.setArweaveDataItemId(dataItemIdBase64Url(id));
        out.setArweavePublishPending(pending);
        out.setArweavePublishedAtMs(publishedAt);
        out.setSignedDataItemBytes(raw == null ? null : raw.length);
    }

    static final class PostBlock {
        String login;
        String bchName;
        int blockNumber;
        byte[] blockHash;
        byte[] blockBytes;
        byte[] dataItemId;
        boolean arweavePublishPending;
        Long arweavePublishedAtMs;
        String supportStarCents = "0";
        String toBchName;
        Integer toBlockNumber;
        byte[] toBlockHash;
        int msgSubType;
        Integer thisLineNumber;
    }

    static final class TextInfo {
        boolean attachmentMetadataValid = true;
        String text = "";
        long createdAtMs = 0L;
    }

    static final class ChannelMeta {
        String channelName;
        String displayName;
        String channelDescription;
        int channelTypeCode;
        int channelTypeVersion;
        String avaAr = "";
        String avaPr = "";
        long avaSize = 0L;
        long createdAtMs = 0L;
        long metaUpdatedAtMs = 0L;
        boolean deleted = false;
        long deletedAtMs = 0L;
        Integer deletedBlockNumber;
    }

    static final class MetaEvent {
        String kind;
        String login;
        String bchName;
        int blockNumber;
        byte[] blockHash;
        Integer lineStep;
        long createdAtMs;
        String title;
        String description;
        String avaAr;
        String avaPr;
        long avaSize;
    }

    static final class PairChannelSelector {
        String ownerBlockchainName;
        int channelRootBlockNumber;
    }
    static String loginFromChainName(String bch) {
        if (bch == null) return null; int d=bch.lastIndexOf('-'); return d>0?bch.substring(0,d):bch;
    }

}
