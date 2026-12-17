package shine.db.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only поиск по серверному индексу актуальных публичных каналов. */
public final class ChannelSearchDAO {
    private ChannelSearchDAO() {}

    public record Match(String ownerLogin, String slug, String displayName, String description,
                        String avatarAr, String avatarPr, String ownerBlockchainName,
                        int rootBlockNumber, String rootBlockHashHex, int subscribersCount) {}

    // LIKE ESCAPE '!' — введённые пользователем %, _ и ! трактуются буквально.
    private static String escapedPattern(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static String normalized(String text) {
        return (text == null ? "" : text.trim()).toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    public static List<Match> search(Connection c, String query, String ownerLogin, int limit) throws SQLException {
        String needle = normalized(query).replaceFirst("^@", "");
        String ownerFilter = normalized(ownerLogin).replaceFirst("^@", "");
        boolean ownerOnly = query != null && query.trim().startsWith("@") && !needle.contains("/");
        String channelNeedle = needle;
        if (needle.contains("/")) {
            String[] parts = needle.split("/", 2);
            if (ownerFilter.isBlank()) ownerFilter = parts[0];
            channelNeedle = parts[1];
        }
        // Если указан owner/название, техническое и публичное название ищем только у владельца.
        boolean hasOwner = !ownerFilter.isBlank();
        String exact = channelNeedle;
        String anywhere = "%" + escapedPattern(exact) + "%";
        String prefix = escapedPattern(exact) + "%";
        String ownerExact = ownerFilter;
        String ownerPrefix = escapedPattern(ownerExact) + "%";
        String ownerAnywhere = "%" + escapedPattern(ownerExact) + "%";
        String sql = """
            SELECT cn.owner_login, cn.slug, cn.display_name, cn.channel_description,
                   cn.ava_ar, cn.ava_pr, cn.owner_bch_name,
                   cn.channel_root_block_number, encode(cn.channel_root_block_hash, 'hex') AS root_hash,
                   COALESCE(cs.subscribers_count, 0) AS subscribers_count
            FROM channel_names_state cn
            LEFT JOIN channel_stats_state cs
              ON cs.owner_bch_name = cn.owner_bch_name
             AND cs.channel_root_block_number = cn.channel_root_block_number
             AND cs.channel_root_block_hash = cn.channel_root_block_hash
            WHERE cn.channel_type_code = 1 AND NOT cn.is_deleted
              AND (? = '' OR replace(lower(cn.owner_login), 'ё','е') LIKE ? ESCAPE '!')
              AND (
                (? = true AND replace(lower(cn.owner_login), 'ё','е') LIKE ? ESCAPE '!')
                OR (? = false AND (
                  replace(lower(cn.display_name), 'ё','е') LIKE ? ESCAPE '!'
                  OR replace(lower(cn.slug), 'ё','е') LIKE ? ESCAPE '!'
                  OR (? = false AND replace(lower(cn.owner_login), 'ё','е') LIKE ? ESCAPE '!')
                  OR (? = true AND ? = '' AND replace(lower(cn.owner_login), 'ё','е') LIKE ? ESCAPE '!')
                ))
              )
            ORDER BY
              CASE
                WHEN replace(lower(cn.display_name), 'ё','е') = ? THEN 0
                WHEN replace(lower(cn.slug), 'ё','е') = ? THEN 1
                WHEN replace(lower(cn.display_name), 'ё','е') LIKE ? ESCAPE '!' THEN 2
                WHEN replace(lower(cn.slug), 'ё','е') LIKE ? ESCAPE '!' THEN 3
                WHEN replace(lower(cn.owner_login), 'ё','е') = ? THEN 4
                WHEN replace(lower(cn.display_name), 'ё','е') LIKE ? ESCAPE '!' THEN 5
                WHEN replace(lower(cn.slug), 'ё','е') LIKE ? ESCAPE '!' THEN 6
                ELSE 7
              END,
              COALESCE(cs.subscribers_count, 0) DESC,
              lower(cn.owner_login), lower(cn.slug), cn.owner_bch_name
            LIMIT ?
            """;
        // ownerOnly = поиск @login. Когда указан владелец — ограничиваем выборку,
        // а пустой сегмент / означает «все каналы этого пользователя».
        String term = exact;
        boolean filterByOwner = hasOwner && !ownerOnly;
        List<Match> matches = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, filterByOwner ? ownerFilter : "");
            ps.setString(i++, ownerPrefix);
            ps.setBoolean(i++, ownerOnly);
            ps.setString(i++, "%" + escapedPattern(term) + "%");
            ps.setBoolean(i++, ownerOnly);
            ps.setString(i++, anywhere);
            ps.setString(i++, anywhere);
            ps.setBoolean(i++, filterByOwner);
            ps.setString(i++, anywhere);
            ps.setBoolean(i++, filterByOwner);
            ps.setString(i++, exact);
            ps.setString(i++, ownerAnywhere);
            ps.setString(i++, term);
            ps.setString(i++, term);
            ps.setString(i++, prefix);
            ps.setString(i++, prefix);
            ps.setString(i++, term);
            ps.setString(i++, anywhere);
            ps.setString(i++, anywhere);
            ps.setInt(i, Math.min(50, Math.max(1, limit)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) matches.add(new Match(
                    rs.getString("owner_login"), rs.getString("slug"), rs.getString("display_name"),
                    rs.getString("channel_description"), rs.getString("ava_ar"), rs.getString("ava_pr"),
                    rs.getString("owner_bch_name"), rs.getInt("channel_root_block_number"),
                    rs.getString("root_hash"), rs.getInt("subscribers_count")
                ));
            }
        }
        return matches;
    }
}
