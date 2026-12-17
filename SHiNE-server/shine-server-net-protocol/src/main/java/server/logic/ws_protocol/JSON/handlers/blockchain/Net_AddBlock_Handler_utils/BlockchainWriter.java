package server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils;

import blockchain.BchBlockEntry;
import blockchain.body.HeaderBody;
import shine.db.dao.BlockchainStateDAO;
import shine.db.dao.BlocksDAO;
import shine.db.dao.ChannelNameStateDAO;
import shine.db.dao.ChannelReadStateDAO;
import shine.db.MsgSubType;
import shine.db.dao.UserParamsDAO;
import shine.db.dao.UserNotificationsStateDAO;
import shine.db.entities.BlockchainStateEntry;
import shine.db.entities.BlockEntry;
import shine.db.entities.ChannelNameStateEntry;
import shine.db.entities.UserParamEntry;
import shine.db.entities.UserNotificationEntry;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Stores the complete CORE/CONTENT container and all derived SHiNE state atomically in PostgreSQL.
 * Local .bch/tmp/marker files are intentionally not used.
 */
public final class BlockchainWriter {


    private final BlocksDAO blocksDAO;
    private final BlockchainStateDAO stateDAO;
    private final ChannelNameStateDAO channelNameStateDAO;
    private final UserParamsDAO userParamsDAO;
    private final UserNotificationsStateDAO userNotificationsStateDAO;
    private final ChannelReadStateDAO channelReadStateDAO = ChannelReadStateDAO.getInstance();

    public BlockchainWriter(BlocksDAO blocksDAO,
                            BlockchainStateDAO stateDAO,
                            UserParamsDAO userParamsDAO,
                            ChannelNameStateDAO channelNameStateDAO,
                            UserNotificationsStateDAO userNotificationsStateDAO) {
        this.blocksDAO = blocksDAO;
        this.stateDAO = stateDAO;
        this.userParamsDAO = userParamsDAO;
        this.channelNameStateDAO = channelNameStateDAO;
        this.userNotificationsStateDAO = userNotificationsStateDAO;
    }

    /**
     * Stores the complete CORE/CONTENT container and all SQL projections in one DB transaction.
     * There is intentionally no .bch/tmp/marker file layer anymore.
     */
    public List<String> appendBlockAndState(String blockchainName,
                                    BchBlockEntry block,
                                    BlockchainStateEntry st,
                                    BlockEntry be,
                                    UserParamEntry userParamEntry,
                                    ChannelNameStateEntry channelNameStateEntry,
                                    ChannelNameStateEntry channelMetaUpdateEntry,
                                    UserNotificationEntry notificationEntry,
                                    boolean replayMode) throws SQLException {

        long nowMs = System.currentTimeMillis();
        byte[] rawBlock = block.toBytes();
        Set<String> counterChangedLogins = new LinkedHashSet<>();
        try (Connection c = shine.db.DbController.getInstance().getConnection()) {
            c.setAutoCommit(false);
            try {
                // blocks_store имеет внешний ключ (login, fork_number) на
                // blockchain_state_store. Сначала создаём/обновляем runtime-state:
                // это позволяет без отдельной предварительной записи принять
                // самый первый HEADER ранее импортированной цепочки.
                var core = block.getCoreRecord();
                if (block.blockNumber > 0) {
                    var previous = blocksDAO.getByNumber(c, blockchainName, block.blockNumber-1);
                    if (previous == null || !java.util.Arrays.equals(previous.getDataItemId(),core.prevCoreId32())
                            || !java.util.Arrays.equals(previous.getBlockHash(),core.prevCoreHash32()))
                        throw new SQLException("Invalid global predecessor");
                }
                if (core.line()!=null) {
                    var previous = blocksDAO.getByNumber(c, blockchainName, core.line().prevLineBlockNumber());
                    if (previous == null || !java.util.Arrays.equals(previous.getDataItemId(),core.prevLineCoreId32())
                            || !java.util.Arrays.equals(previous.getBlockHash(),core.line().prevLineCoreHash32()))
                        throw new SQLException("Invalid line predecessor");
                }
                st.setLastBlockNumber(block.blockNumber);
                st.setLastBlockHash(block.getHash32());
                st.setFileSizeBytes(st.getFileSizeBytes() + rawBlock.length);
                st.setUpdatedAtMs(nowMs);
                stateDAO.upsert(c, st);

                if (block.body instanceof HeaderBody header) {
                    blocksDAO.insert(c, be, header.accountType, header.previousAccounts);
                    try (var ps = c.prepareStatement("SELECT shine_refresh_header_identity(?)")) {
                        ps.setString(1, be.getLogin()); ps.execute();
                    }
                } else {
                    blocksDAO.insert(c, be);
                }
                if (be.isArweavePublishPending() && block.isCoreContent()) {
                    byte[] contentHash = block.getCoreRecord().contentHash32();
                    blocksDAO.insertPublication(c, be, block.getContentDataItem().id32(), contentHash,
                            block.getOwner32(), block.prevHash32, nowMs);
                }

                if (userParamEntry != null) userParamsDAO.upsertIfNewer(c, userParamEntry);
                if (channelNameStateEntry != null) {
                    if (replayMode) channelNameStateDAO.insertOrReplaceWithNewerRoot(c, channelNameStateEntry);
                    else channelNameStateDAO.insert(c, channelNameStateEntry);
                }
                if (channelMetaUpdateEntry != null) channelNameStateDAO.updateMeta(c, channelMetaUpdateEntry);
                if (notificationEntry != null) userNotificationsStateDAO.upsert(c, notificationEntry);

                int msgType = block.type & 0xFFFF;
                int msgSubType = block.subType & 0xFFFF;
                Integer lineCode = be.getLineCode();
                boolean channelVisibilityChanged = false;
                if (msgType == 1 && lineCode != null && lineCode > 0) {
                    if (msgSubType == (MsgSubType.TEXT_CHANNEL_DELETE & 0xFFFF)) {
                        channelVisibilityChanged = channelNameStateDAO.updateDeletedState(
                                c, blockchainName, lineCode, true, block.timestamp * 1000L, block.blockNumber);
                    } else if (isPublicChannelPublication(msgType, msgSubType)) {
                        channelVisibilityChanged = channelNameStateDAO.updateDeletedState(
                                c, blockchainName, lineCode, false, 0L, null);
                    }
                    if (channelVisibilityChanged) counterChangedLogins.addAll(refreshChannelVisibilityStats(c, blockchainName, lineCode));
                }
                if (!replayMode && isPublicChannelPublication(msgType, msgSubType) && lineCode != null && lineCode >= 0) {
                    String channelName = channelReadStateDAO.resolvePublicChannelNameByRoot(c, blockchainName, lineCode);
                    if (channelName != null && !channelName.isBlank()) {
                        counterChangedLogins.addAll(channelReadStateDAO.incrementUnreadForSubscribers(
                                c, blockchainName, channelName, MsgSubType.CONNECTION_FOLLOW, nowMs));
                    }
                }

                if (!replayMode && msgType == 3
                        && msgSubType == (MsgSubType.CONNECTION_UNFOLLOW & 0xFFFF)
                        && be.getToBchName() != null && !be.getToBchName().isBlank()
                        && be.getToBlockNumber() != null && be.getToBlockNumber() >= 0) {
                    if (channelReadStateDAO.deleteForUnfollowTarget(
                            c, be.getLogin(), be.getToBchName(), be.getToBlockNumber())) {
                        counterChangedLogins.add(be.getLogin());
                    }
                }

                c.commit();
            } catch (Exception e) {
                try { c.rollback(); } catch (Exception ignored) {}
                if (e instanceof SQLException se) throw se;
                throw new SQLException("appendBlockAndState failed", e);
            } finally {
                try { c.setAutoCommit(true); } catch (Exception ignored) {}
            }
        }
        return new ArrayList<>(counterChangedLogins);
    }

    private static List<String> refreshChannelVisibilityStats(Connection c, String blockchainName, int lineCode) throws SQLException {
        String sql = """
                SELECT owner_login, channel_root_block_hash
                FROM channel_names_state
                WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number=?
                LIMIT 1
                """;
        String ownerLogin = null;
        byte[] rootHash = null;
        try (var ps = c.prepareStatement(sql)) {
            ps.setString(1, loginFromBlockchainName(blockchainName));
            ps.setInt(2, lineCode);
            try (var rs = ps.executeQuery()) {
                if (rs.next()) {
                    ownerLogin = rs.getString("owner_login");
                    rootHash = rs.getBytes("channel_root_block_hash");
                }
            }
        }
        if (ownerLogin == null || ownerLogin.isBlank() || rootHash == null) return List.of();

        Set<String> affected = new LinkedHashSet<>();
        affected.add(ownerLogin);
        try (var ps = c.prepareStatement("SELECT shine_refresh_user_stats(?)")) {
            ps.setString(1, ownerLogin);
            ps.execute();
        }

        String followersSql = """
                SELECT DISTINCT cs.login
                FROM connections_state cs
                WHERE cs.rel_type=?
                  AND LOWER(cs.to_login)=LOWER(?)
                  AND cs.to_block_number=?
                  AND cs.to_block_hash=?
                """;
        try (var ps = c.prepareStatement(followersSql)) {
            ps.setInt(1, MsgSubType.CONNECTION_FOLLOW);
            ps.setString(2, ownerLogin);
            ps.setInt(3, lineCode);
            ps.setBytes(4, rootHash);
            try (var rs = ps.executeQuery(); var refresh = c.prepareStatement("SELECT shine_refresh_user_stats(?)")) {
                while (rs.next()) {
                    String follower = rs.getString(1);
                    if (follower == null || follower.isBlank()) continue;
                    refresh.setString(1, follower);
                    refresh.execute();
                    affected.add(follower);
                }
            }
        }
        return new ArrayList<>(affected);
    }

    private static String loginFromBlockchainName(String blockchainName) {
        if (blockchainName == null) return "";
        int dash = blockchainName.lastIndexOf('-');
        return dash > 0 ? blockchainName.substring(0, dash) : blockchainName;
    }

    private static boolean isPublicChannelPublication(int msgType, int msgSubType) {
        if (msgType != 1) return false;
        return msgSubType == (MsgSubType.TEXT_POST & 0xFFFF)
                || msgSubType == (MsgSubType.TEXT_REPOST & 0xFFFF)
                || msgSubType == (MsgSubType.TEXT_ENTRYPOINT & 0xFFFF)
                || msgSubType == (MsgSubType.TEXT_EXERCISE & 0xFFFF)
                || msgSubType == (MsgSubType.TEXT_SERVICE & 0xFFFF)
                || msgSubType == (MsgSubType.TEXT_COURSE & 0xFFFF);
    }
}
