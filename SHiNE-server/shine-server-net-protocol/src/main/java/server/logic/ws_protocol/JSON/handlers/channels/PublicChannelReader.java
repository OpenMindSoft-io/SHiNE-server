package server.logic.ws_protocol.JSON.handlers.channels;

import shine.db.MsgSubType;
import shine.db.dao.CanonicalChainResolver;
import java.sql.*;
import java.util.*;

import static server.logic.ws_protocol.JSON.handlers.channels.ChannelsReadSupport.*;

/** Чтение только stories и именованных публичных каналов текущей истории. */
public final class PublicChannelReader {
    private PublicChannelReader() {}
    public record Stats(int shining, int ordinary, int all, int replies, int reposts, int ratings, String starCents) {}
    public record Post(int ordinal, String author, String name, String avatar, long time, String text, boolean attachments, Stats stats) {}
    public record Channel(int status, String title, String description, String avatar, int total, int subscribers,
                          List<Post> posts, List<Post> replies) {}

    private static Channel error(int status) {
        return new Channel(status, "", "", "", 0, 0, List.of(), List.of());
    }

    public static Channel read(Connection c, String login, String chain, String slug,
                               int ordinal, int offset, int size, boolean about) throws SQLException {
        int root = 0;
        if (!slug.equalsIgnoreCase("stories")) {
            try (var ps = c.prepareStatement("""
                    SELECT channel_root_block_number, channel_root_block_hash, is_deleted
                    FROM channel_names_state WHERE lower(owner_login)=lower(?) AND lower(slug)=lower(?)
                    AND channel_type_code=1 AND channel_root_block_number>0
                    """)) {
                ps.setString(1, login);
                ps.setString(2, slug);
                try (var rs = ps.executeQuery()) {
                    boolean found = false;
                    while (rs.next()) {
                        int number = rs.getInt(1);
                        if (!Arrays.equals(rs.getBytes(2), CanonicalChainResolver.getInstance().getHash(c, chain, number))) continue;
                        if (rs.getBoolean(3)) return error(410);
                        root = number;
                        found = true;
                        break;
                    }
                    if (!found) return error(404);
                }
            }
        }
        var meta = detectChannelMeta(c, chain, root);
        if (meta.channelTypeCode != (root == 0 ? 0 : 1) || !slug.equalsIgnoreCase(meta.channelName)) return error(404);
        if (meta.deleted) return error(410);
        int count = countPosts(c, chain, root);
        if (ordinal > count) return error(404);
        List<Post> posts = new ArrayList<>(), replies = new ArrayList<>();
        if (!about) {
            boolean single = ordinal > 0;
            var rows = channelPosts(c, chain, root, single ? 1 : size, single, single ? ordinal - 1 : offset);
            var stats = statistics(c,login,rows);
            for (var row : rows) {
                var edit = supportsEditPostVersions(row.msgSubType) ? loadLastVersion(c, chain, row.blockNumber, row.blockHash) : null;
                posts.add(post(single ? ordinal : count - offset - posts.size(), login, "", "", row.blockBytes,
                        edit == null ? null : edit.blockBytes, stats.get(row.blockNumber)));
                if (single) replies = replies(c, row, offset, size + 1);
            }
        }
        return new Channel(200, meta.displayName, meta.channelDescription, meta.avaAr, count,
                Net_GetChannelMessages_Handler.loadSubscribersCount(c,chain,root,meta.channelTypeCode),posts,replies);
    }

    // Отбираем цели только из уже проверенной страницы канала. Один запрос на всю страницу.
    private static Map<Integer,Stats> statistics(Connection c,String login,List<PostBlock> rows) throws SQLException {
        if (rows.isEmpty()) return Map.of();
        String values = String.join(",",Collections.nCopies(rows.size(), "(?::integer,?::bytea)"));
        String sql = """
                WITH targets(n,h) AS (VALUES %s)
                SELECT t.n, s.primary_likes_count, s.shining_likes_count, s.replies_count,
                       counts.reposts,counts.ratings,s.likes_count
                FROM targets t LEFT JOIN message_stats s ON lower(s.to_login)=lower(?)
                    AND s.to_block_number=t.n AND s.to_block_hash=t.h
                LEFT JOIN LATERAL (
                    SELECT count(*) FILTER (WHERE b.msg_sub_type=?) AS reposts,
                           count(*) FILTER (WHERE b.msg_sub_type=?) AS ratings
                    FROM blocks b
                    WHERE b.msg_type=1 AND b.msg_sub_type IN (?,?) AND lower(b.to_login)=lower(?)
                      AND b.to_block_number=t.n AND b.to_block_hash=t.h
                      AND b.fork_number=shine_active_fork(b.login,b.block_number)
                      AND (b.msg_sub_type<>? OR b.line_code=0 OR EXISTS (
                          SELECT 1 FROM channel_names_state ch WHERE lower(ch.owner_login)=lower(b.login)
                          AND ch.channel_root_block_number=b.line_code AND ch.channel_type_code=1 AND NOT ch.is_deleted))
                ) counts ON TRUE
                """.formatted(values);
        var result = new HashMap<Integer,Stats>();
        var stars = new HashMap<Integer,String>();
        try (var ps=c.prepareStatement(sql)) {
            int i=1;
            for (var row:rows) {
                ps.setInt(i++,row.blockNumber);
                ps.setBytes(i++,row.blockHash);
                stars.put(row.blockNumber,row.supportStarCents);
            }
            ps.setString(i++,login);
            ps.setInt(i++,MsgSubType.TEXT_REPOST);
            ps.setInt(i++,MsgSubType.TEXT_RATING);
            ps.setInt(i++,MsgSubType.TEXT_REPOST);
            ps.setInt(i++,MsgSubType.TEXT_RATING);
            ps.setString(i++,login);
            ps.setInt(i,MsgSubType.TEXT_REPOST);
            try (var rs=ps.executeQuery()) {
                while(rs.next()) {
                    int number=rs.getInt(1), shining=rs.getInt(3);
                    result.put(number,new Stats(shining,Math.max(0,rs.getInt(2)-shining),
                            rs.getInt(7),rs.getInt(4),rs.getInt(5),rs.getInt(6),stars.get(number)));
                }
            }
        }
        return result;
    }

    private static Post post(int number, String author, String name, String avatar, byte[] original, byte[] edit, Stats stats) {
        var first = parseTextAndTime(original);
        var current = edit == null ? first : parseTextAndTime(edit);
        return new Post(number, author, name, avatar, first.createdAtMs, current.text, current.attachmentMetadataValid, stats);
    }

    private static List<Post> replies(Connection c, PostBlock target, int offset, int limit) throws SQLException {
        List<Post> out = new ArrayList<>();
        try (var ps = c.prepareStatement("""
                SELECT coalesce(p.login,b.login),b.block_bytes,(SELECT e.block_bytes FROM blocks e
                  WHERE lower(e.login)=lower(b.login) AND e.msg_type=1 AND e.msg_sub_type=?
                  AND e.to_block_number=b.block_number AND e.to_block_hash=b.block_hash
                  AND e.fork_number=shine_active_fork(e.login,e.block_number)
                  ORDER BY e.block_number DESC LIMIT 1),
                       concat_ws(' ',p.first_name,p.last_name),p.ava_ar,
                       s.shining_likes_count,s.primary_likes_count,s.likes_count,s.replies_count
                FROM blocks b
                LEFT JOIN user_profile_state p ON lower(p.login)=lower(b.login)
                LEFT JOIN message_stats s ON lower(s.to_login)=lower(b.login)
                    AND s.to_block_number=b.block_number AND s.to_block_hash=b.block_hash
                WHERE b.msg_type=1 AND b.msg_sub_type IN (?,?)
                AND b.to_block_number=? AND b.to_block_hash=? AND lower(b.to_login)=lower(?)
                AND b.fork_number=shine_active_fork(b.login,b.block_number)
                ORDER BY b.block_number,b.login LIMIT ? OFFSET ?
                """)) {
            ps.setInt(1, MsgSubType.TEXT_EDIT_REPLY);
            ps.setInt(2, MsgSubType.TEXT_REPLY);
            ps.setInt(3, MsgSubType.TEXT_RATING);
            ps.setInt(4, target.blockNumber);
            ps.setBytes(5, target.blockHash);
            ps.setString(6, target.login);
            ps.setInt(7, limit);
            ps.setInt(8, offset);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) {
                    int shining=rs.getInt(6);
                    var stats=new Stats(shining,Math.max(0,rs.getInt(7)-shining),rs.getInt(8),rs.getInt(9),0,0,"0");
                    out.add(post(0,rs.getString(1),rs.getString(4).trim(),rs.getString(5),rs.getBytes(2),rs.getBytes(3),stats));
                }
            }
        }
        return out;
    }
}
