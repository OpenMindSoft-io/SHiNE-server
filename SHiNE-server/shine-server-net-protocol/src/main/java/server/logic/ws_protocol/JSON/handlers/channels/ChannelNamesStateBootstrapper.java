package server.logic.ws_protocol.JSON.handlers.channels;

import blockchain.BchBlockEntry;
import blockchain.MsgSubType;
import blockchain.body.CreateChannelBody;
import blockchain.body.TextLineBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import shine.db.DbController;
import shine.db.channels.ChannelNameRules;
import shine.db.dao.ChannelNameStateDAO;
import shine.db.entities.ChannelNameStateEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ChannelNamesStateBootstrapper {
    private static final Logger log = LoggerFactory.getLogger(ChannelNamesStateBootstrapper.class);
    private static final int MSG_TYPE_TECH = 0;
    private static final int MSG_TYPE_TEXT = 1;
    private static final int MSG_SUB_TYPE_CREATE_CHANNEL = 1;
    private static volatile boolean bootstrapped;

    private ChannelNamesStateBootstrapper() {}

    public static void bootstrapOrFailFast() {
        if (bootstrapped) return;
        synchronized (ChannelNamesStateBootstrapper.class) {
            if (bootstrapped) return;
            rebuildFromBlocksOrThrow();
            bootstrapped = true;
        }
    }

    private static void rebuildFromBlocksOrThrow() {
        ChannelNameStateDAO dao = ChannelNameStateDAO.getInstance();
        List<ChannelNameStateEntry> entries = new ArrayList<>();
        Map<String, ChannelNameStateEntry> entriesByOwnerTypeSlug = new LinkedHashMap<>();
        Map<ChannelRoot, ChannelNameStateEntry> replacedRoots = new LinkedHashMap<>();
        List<String> conflicts = new ArrayList<>();
        List<String> skipped = new ArrayList<>();

        String sql = """
                SELECT login, bch_name, block_number, block_hash, block_bytes
                FROM blocks
                WHERE msg_type = ? AND msg_sub_type = ?
                  AND fork_number=shine_active_fork(login, block_number)
                ORDER BY LOWER(login), block_number
                """;

        try (Connection c = DbController.getInstance().getConnection()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setInt(1, MSG_TYPE_TECH);
                    ps.setInt(2, MSG_SUB_TYPE_CREATE_CHANNEL);

                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String ownerLogin = rs.getString("login");
                            String ownerBch = rs.getString("bch_name");
                            int blockNumber = rs.getInt("block_number");
                            byte[] blockHash = rs.getBytes("block_hash");
                            byte[] blockBytes = rs.getBytes("block_bytes");

                            final BchBlockEntry parsed;
                            final CreateChannelBody createChannelBody;
                            try {
                                parsed = BchBlockEntry.fromCoreContent(blockBytes);
                                if (!(parsed.body instanceof CreateChannelBody ccb)) continue;
                                createChannelBody = ccb;
                            } catch (Exception parseError) {
                                skipped.add(ownerBch + "#" + blockNumber + " (parse_error)");
                                continue;
                            }

                            String displayName;
                            final String slug;
                            String channelDescription;
                            final int channelTypeCode;
                            final int channelTypeVersion;
                            String avaAr = "";
                            String avaPr = "";
                            long avaSize = 0L;
                            long metaUpdatedAtMs = 0L;
                            try {
                                displayName = ChannelNameRules.normalizeDisplayName(createChannelBody.channelName);
                                slug = ChannelNameRules.toCanonicalSlug(displayName);
                                channelDescription = ChannelNameRules.normalizeDisplayName(createChannelBody.channelDescription);
                                channelTypeCode = Short.toUnsignedInt(createChannelBody.channelTypeCode);
                                channelTypeVersion = Short.toUnsignedInt(createChannelBody.channelTypeVersion);
                                if (channelTypeCode == (CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF)) {
                                    ChannelMetaTextParser.Parsed createMeta = ChannelMetaTextParser.parseStrict(channelDescription, displayName);
                                    displayName = createMeta.title();
                                    channelDescription = createMeta.description();
                                    avaAr = createMeta.avaAr();
                                    avaPr = createMeta.avaPr();
                                    avaSize = createMeta.avaSize();
                                    metaUpdatedAtMs = parsed.timestamp * 1000L;
                                }
                            } catch (Exception badName) {
                                skipped.add(ownerBch + "#" + blockNumber + " (invalid_name)");
                                continue;
                            }

                            ChannelNameStateEntry entry = new ChannelNameStateEntry();
                            entry.setSlug(slug);
                            entry.setDisplayName(displayName);
                            entry.setChannelDescription(channelDescription == null ? "" : channelDescription);
                            entry.setAvaAr(avaAr);
                            entry.setAvaPr(avaPr);
                            entry.setAvaSize(avaSize);
                            entry.setMetaUpdatedAtMs(metaUpdatedAtMs);
                            entry.setOwnerLogin(ownerLogin);
                            entry.setOwnerBlockchainName(ownerBch);
                            entry.setChannelTypeCode(channelTypeCode);
                            entry.setChannelTypeVersion(channelTypeVersion);
                            entry.setChannelRootBlockNumber(blockNumber);
                            entry.setChannelRootBlockHash(blockHash);
                            entry.setCreatedAtMs(parsed.timestamp * 1000L);
                            String ownerTypeSlug = ownerLogin.toLowerCase(Locale.ROOT) + "|" + channelTypeCode + "|" + slug;
                            ChannelNameStateEntry previous = entriesByOwnerTypeSlug.put(ownerTypeSlug, entry);
                            if (previous != null) {
                                replacedRoots.put(new ChannelRoot(previous.getOwnerBlockchainName(), previous.getChannelRootBlockNumber(), previous.getChannelRootBlockHash()), entry);
                                conflicts.add("owner/type/slug=\"" + ownerTypeSlug + "\" conflicts: "
                                        + previous.getOwnerBlockchainName() + "#" + previous.getChannelRootBlockNumber()
                                        + " vs " + ownerBch + "#" + blockNumber + "; kept newest root");
                            }
                        }
                    }
                }

                entries.addAll(entriesByOwnerTypeSlug.values());

                dao.clearAll(c);
                dao.insertAll(c, entries);
                redirectFollowedChannelRoots(c, replacedRoots);

                applyMetaUpdates(c, dao, entries, skipped);
                applyDeletionStates(c, dao, skipped);
                // v18: counters are a projection, so rebuild them from current state after a full channel-name bootstrap.
                try (PreparedStatement ps = c.prepareStatement("SELECT shine_refresh_user_stats(login) FROM user_identity_current")) {
                    ps.execute();
                }
                try (PreparedStatement ps = c.prepareStatement("""
                        SELECT shine_refresh_channel_follow_stats(owner_bch_name, channel_root_block_number, channel_root_block_hash)
                        FROM channel_names_state
                        WHERE channel_type_code = 1
                        """)) {
                    ps.execute();
                }
                c.commit();
                log.info("channel_names_state bootstrapped: {}", entries.size());
                if (!conflicts.isEmpty()) {
                    log.warn("channel_names_state bootstrap detected {} slug conflicts (kept newest root)", conflicts.size());
                    int preview = Math.min(conflicts.size(), 10);
                    for (int i = 0; i < preview; i++) {
                        log.warn("channel_names_state conflict: {}", conflicts.get(i));
                    }
                }
                if (!skipped.isEmpty()) {
                    log.warn("channel_names_state bootstrap skipped {} legacy entries", skipped.size());
                    int preview = Math.min(skipped.size(), 10);
                    for (int i = 0; i < preview; i++) {
                        log.warn("channel_names_state skipped: {}", skipped.get(i));
                    }
                }
            } catch (Exception e) {
                try {
                    c.rollback();
                } catch (Exception ignored) {
                }
                throw e;
            } finally {
                try {
                    c.setAutoCommit(true);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to bootstrap channel_names_state", e);
        }
    }

    /** Connections are a mutable projection. Keep follows on the current root when a legacy duplicate is replaced. */
    private static void redirectFollowedChannelRoots(Connection c,
                                                     Map<ChannelRoot, ChannelNameStateEntry> replacedRoots) throws Exception {
        String sql = """
                UPDATE connections_state
                SET to_block_number = ?, to_block_hash = ?
                WHERE LOWER(to_login) = LOWER(?)
                  AND to_block_number = ?
                  AND to_block_hash = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (Map.Entry<ChannelRoot, ChannelNameStateEntry> replacement : replacedRoots.entrySet()) {
                ChannelRoot oldRoot = replacement.getKey();
                ChannelNameStateEntry current = replacement.getValue();
                ps.setInt(1, current.getChannelRootBlockNumber());
                ps.setBytes(2, current.getChannelRootBlockHash());
                ps.setString(3, current.getOwnerLogin());
                ps.setInt(4, oldRoot.blockNumber());
                ps.setBytes(5, oldRoot.blockHash());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void applyDeletionStates(Connection c, ChannelNameStateDAO dao, List<String> skipped) throws Exception {
        String sql = """
                SELECT bch_name, block_number, block_bytes, msg_sub_type
                FROM blocks
                WHERE msg_type = ? AND msg_sub_type IN (?, ?, ?, ?, ?, ?, ?)
                  AND fork_number=shine_active_fork(login, block_number)
                ORDER BY LOWER(login), block_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, MSG_TYPE_TEXT);
            ps.setInt(2, MsgSubType.TEXT_CHANNEL_DELETE);
            ps.setInt(3, MsgSubType.TEXT_POST);
            ps.setInt(4, MsgSubType.TEXT_REPOST);
            ps.setInt(5, MsgSubType.TEXT_ENTRYPOINT);
            ps.setInt(6, MsgSubType.TEXT_EXERCISE);
            ps.setInt(7, MsgSubType.TEXT_SERVICE);
            ps.setInt(8, MsgSubType.TEXT_COURSE);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String ownerBch = rs.getString("bch_name");
                    int blockNumber = rs.getInt("block_number");
                    try {
                        BchBlockEntry parsed = BchBlockEntry.fromCoreContent(rs.getBytes("block_bytes"));
                        if (!(parsed.body instanceof TextLineBody body) || body.lineCode() <= 0) continue;
                        boolean deleted = rs.getInt("msg_sub_type") == (MsgSubType.TEXT_CHANNEL_DELETE & 0xFFFF);
                        dao.updateDeletedState(c, ownerBch, body.lineCode(), deleted, deleted ? parsed.timestamp * 1000L : 0L, deleted ? blockNumber : null);
                    } catch (Exception e) {
                        skipped.add(ownerBch + "#" + blockNumber + " (invalid_channel_state_event)");
                    }
                }
            }
        }
    }

    private record ChannelRoot(String ownerBlockchainName, int blockNumber, byte[] blockHash) {}

    private static void applyMetaUpdates(Connection c,
                                         ChannelNameStateDAO dao,
                                         List<ChannelNameStateEntry> entries,
                                         List<String> skipped) throws Exception {
        Map<String, String> fallbackTitles = new LinkedHashMap<>();
        for (ChannelNameStateEntry entry : entries) {
            fallbackTitles.put(entry.getOwnerLogin().toLowerCase() + "#" + entry.getChannelRootBlockNumber(), entry.getSlug());
        }

        String sql = """
                SELECT login, bch_name, block_number, block_bytes
                FROM blocks
                WHERE msg_type = ? AND msg_sub_type = ?
                  AND fork_number=shine_active_fork(login, block_number)
                ORDER BY LOWER(login), block_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, MSG_TYPE_TEXT);
            ps.setInt(2, MsgSubType.TEXT_CHANNEL_META);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String ownerLogin = rs.getString("login");
                    String ownerBch = rs.getString("bch_name");
                    int blockNumber = rs.getInt("block_number");
                    byte[] blockBytes = rs.getBytes("block_bytes");
                    try {
                        BchBlockEntry parsed = BchBlockEntry.fromCoreContent(blockBytes);
                        if (!(parsed.body instanceof TextLineBody metaBody)) continue;
                        int lineCode = metaBody.lineCode();
                        String fallbackTitle = fallbackTitles.get(ownerLogin.toLowerCase() + "#" + lineCode);
                        if (fallbackTitle == null) continue;
                        ChannelMetaTextParser.Parsed parsedMeta = ChannelMetaTextParser.parseStrict(metaBody.message, fallbackTitle);

                        ChannelNameStateEntry update = new ChannelNameStateEntry();
                        update.setOwnerLogin(ownerLogin);
                        update.setOwnerBlockchainName(ownerBch);
                        update.setChannelRootBlockNumber(lineCode);
                        update.setDisplayName(parsedMeta.title());
                        update.setChannelDescription(parsedMeta.description());
                        update.setAvaAr(parsedMeta.avaAr());
                        update.setAvaPr(parsedMeta.avaPr());
                        update.setAvaSize(parsedMeta.avaSize());
                        update.setMetaUpdatedAtMs(parsed.timestamp * 1000L);
                        dao.updateMeta(c, update);
                    } catch (Exception e) {
                        skipped.add(ownerBch + "#" + blockNumber + " (invalid_meta)");
                    }
                }
            }
        }
    }
}
