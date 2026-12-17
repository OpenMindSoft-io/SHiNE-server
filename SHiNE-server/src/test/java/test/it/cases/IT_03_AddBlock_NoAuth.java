package test.it.cases;

import blockchain.MsgSubType;
import blockchain.body.ConnectionBody;
import blockchain.body.CreateChannelBody;
import blockchain.body.HeaderBody;
import blockchain.body.TextLineBody;
import blockchain.body.TextReplyBody;
import shine.db.DbController;
import test.it.blockchain.AddBlockSender;
import test.it.blockchain.ChainState;
import test.it.utils.TestConfig;
import test.it.utils.log.TestLog;
import test.it.utils.log.TestResult;
import test.it.utils.ws.WsSession;

import java.time.Duration;
import utils.crypto.Ed25519Util;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * IT_03_AddBlock_NoAuth — сценарий блоков (новый формат + каналы + связи).
 *
 * CONNECTION (type=3):
 *  - всегда имеет hasLine (lineCode+prevLineNumber+prevLineHash32+thisLineNumber)
 *  - всегда имеет target:
 *      toLogin + toForkNumber + toBlockGlobalNumber + toBlockHash32
 *
 * Правило target для связей/подписок:
 *  - FRIEND/CONTACT -> target = HEADER цели (blockNumber=0)
 *  - FOLLOW пользователя -> target = HEADER цели (blockNumber=0)
 *  - FOLLOW канала -> target = ROOT канала:
 *      канал "0" -> HEADER (0)
 *      канал "X" -> CREATE_CHANNEL (blockNumber create_channel)
 */
public class IT_03_AddBlock_NoAuth {

    public static void main(String[] args) {
        TestLog.info("Standalone: этот тест требует заранее существующих пользователей в актуальном PDA snapshot");
        String summary = run();
        System.out.println(summary);
    }

    public static String run() {
        TestResult r = new TestResult("IT_03_AddBlock_NoAuth");

        String u1 = TestConfig.LOGIN();
        String u2 = TestConfig.LOGIN2();
        String u3 = TestConfig.LOGIN3();

        String bch1 = TestConfig.getBlockchainName(u1);
        String bch2 = TestConfig.getBlockchainName(u2);
        String bch3 = TestConfig.getBlockchainName(u3);

        Duration t = Duration.ofSeconds(1);

        try (WsSession ws = WsSession.open()) {

            if (TestConfig.DEBUG()) {
                TestLog.titleBlock(
                        "IT_03:\n" +
                        " USER1=" + u1 + " bch=" + bch1 + "\n" +
                        " USER2=" + u2 + " bch=" + bch2 + "\n" +
                        " USER3=" + u3 + " bch=" + bch3 + "\n" +
                        "\nСценарий: каналы + кросс-чейн reply + connections (follow/friend/contact/uncontact)."
                );
            }

            // =========================
            // USER1
            // =========================
            ChainState st1 = new ChainState();
            AddBlockSender sender1 = new AddBlockSender(ws, st1, u1, bch1, TestConfig.getBlockchainPrivatKey(u1));

            sender1.send(HeaderBody.identity(u1, Ed25519Util.derivePublicKey(TestConfig.getBlockchainPrivatKey(u1)), "", HeaderBody.ALTERNATIVE, java.util.List.of()), t);
            assertTrue(st1.hasHeader());

            int u1HeaderBlock = 0;
            byte[] u1HeaderHash = st1.getHash32(u1HeaderBlock);
            assertNotNull(u1HeaderHash);

            // канал "0" root = HEADER (0)
            int root0 = st1.rootChannel0();

            // POST в канал "0"
            {
                var ln = st1.nextTextLineByRoot(root0);
                sender1.send(new TextLineBody(
                        root0,
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        MsgSubType.TEXT_POST,
                        null, null, null, null,
                        "U1: story/post in channel 0"
                ), t);
            }

            int post0Block = st1.lastBlockNumber();
            byte[] post0Hash = st1.getHash32(post0Block);
            assertNotNull(post0Hash);

            // CREATE_CHANNEL "News" (TECH line)
            int newsRootBlock;
            byte[] newsRootHash;
            {
                var ln = st1.nextLineByType(ChainState.TYPE_TECH);
                sender1.send(new CreateChannelBody(
                        0, // lineCode TECH
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        "News",
                        "",
                        CreateChannelBody.CHANNEL_TYPE_PUBLIC,
                        CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT
                ), t);

                newsRootBlock = st1.lastBlockNumber(); // root канала = blockNumber этого CREATE_CHANNEL
                newsRootHash = st1.getHash32(newsRootBlock);
                assertNotNull(newsRootHash);

                st1.registerTextChannelRoot(newsRootBlock, newsRootHash);
            }

            // CREATE_CHANNEL "Updates" — второй публичный канал того же владельца
            int updatesRootBlock;
            byte[] updatesRootHash;
            {
                var ln = st1.nextLineByType(ChainState.TYPE_TECH);
                sender1.send(new CreateChannelBody(
                        0,
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        "Updates",
                        "",
                        CreateChannelBody.CHANNEL_TYPE_PUBLIC,
                        CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT
                ), t);

                updatesRootBlock = st1.lastBlockNumber();
                updatesRootHash = st1.getHash32(updatesRootBlock);
                assertNotNull(updatesRootHash);

                st1.registerTextChannelRoot(updatesRootBlock, updatesRootHash);
            }

            // POST #0 в канал "News"
            int newsPost0Block;
            byte[] newsPost0Hash;
            {
                var ln = st1.nextTextLineByRoot(newsRootBlock);
                sender1.send(new TextLineBody(
                        newsRootBlock,
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        MsgSubType.TEXT_POST,
                        null, null, null, null,
                        "U1: News post #0"
                ), t);

                newsPost0Block = st1.lastBlockNumber();
                newsPost0Hash = st1.getHash32(newsPost0Block);
                assertNotNull(newsPost0Hash);
            }

            // POST #1 в канал "News"
            {
                var ln = st1.nextTextLineByRoot(newsRootBlock);
                sender1.send(new TextLineBody(
                        newsRootBlock,
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        MsgSubType.TEXT_POST,
                        null, null, null, null,
                        "U1: News post #1"
                ), t);
            }

            // EDIT_POST -> compact target на собственный оригинальный POST: number + hash
            {
                var ln = st1.nextTextLineByRoot(newsRootBlock);
                sender1.send(new TextLineBody(
                        newsRootBlock,
                        ln.prevLineNumber, ln.prevLineHash32, ln.thisLineNumber,
                        MsgSubType.TEXT_EDIT_POST,
                        null, null,
                        newsPost0Block,
                        newsPost0Hash,
                        "U1: News post #0 (EDIT)"
                ), t);
            }

            // =========================
            // USER2
            // =========================
            ChainState st2 = new ChainState();
            AddBlockSender sender2 = new AddBlockSender(ws, st2, u2, bch2, TestConfig.getBlockchainPrivatKey(u2));

            sender2.send(HeaderBody.identity(u2, Ed25519Util.derivePublicKey(TestConfig.getBlockchainPrivatKey(u2)), "", HeaderBody.ALTERNATIVE, java.util.List.of()), t);
            assertTrue(st2.hasHeader());

            int u2HeaderBlock = 0;
            byte[] u2HeaderHash = st2.getHash32(u2HeaderBlock);
            assertNotNull(u2HeaderHash);

            // =========================
            // СВЯЗИ (CONNECTION)
            // =========================

            // 1) U1 подписался на U2 (FOLLOW на пользователя -> target=HEADER U2)
            sendConnection(sender1, st1, MsgSubType.CONNECTION_FOLLOW,
                    u2, u2HeaderBlock, u2HeaderHash,
                    "U1 follows U2 (target=U2 HEADER)", t);

            // 2) U2 подписался на канал U1 "News" (FOLLOW на канал -> target=root CREATE_CHANNEL U1)
            sendConnection(sender2, st2, MsgSubType.CONNECTION_FOLLOW,
                    u1, newsRootBlock, newsRootHash,
                    "U2 follows U1 channel 'News' (target=U1 CREATE_CHANNEL root)", t);

            // 3) U2 подписался на второй канал U1 "Updates"
            sendConnection(sender2, st2, MsgSubType.CONNECTION_FOLLOW,
                    u1, updatesRootBlock, updatesRootHash,
                    "U2 follows U1 channel 'Updates' (target=U1 CREATE_CHANNEL root)", t);

            assertEquals(2, countConnectionsByOwner(u2, u1),
                    "U2 должен иметь две отдельные записи подписки на каналы U1");
            assertEquals(2, countFollowingChannels(u2),
                    "following_channels_count должен учитывать два разных канала одного владельца");
            assertEquals(1, countSubscribers(bch1, newsRootBlock, newsRootHash),
                    "У канала News должен быть 1 подписчик");
            assertEquals(1, countSubscribers(bch1, updatesRootBlock, updatesRootHash),
                    "У канала Updates должен быть 1 подписчик");

            // 4) FRIEND взаимно (на HEADER)
            sendConnection(sender1, st1, MsgSubType.CONNECTION_CLOSE_FRIEND,
                    u2, u2HeaderBlock, u2HeaderHash,
                    "U1 -> U2: FRIEND", t);

            sendConnection(sender2, st2, MsgSubType.CONNECTION_CLOSE_FRIEND,
                    u1, u1HeaderBlock, u1HeaderHash,
                    "U2 -> U1: FRIEND", t);

            // 5) CONTACT несколько
            sendConnection(sender1, st1, MsgSubType.CONNECTION_CONTACT,
                    u2, u2HeaderBlock, u2HeaderHash,
                    "U1 -> U2: CONTACT", t);

            sendConnection(sender2, st2, MsgSubType.CONNECTION_CONTACT,
                    u1, u1HeaderBlock, u1HeaderHash,
                    "U2 -> U1: CONTACT", t);

            // =========================
            // USER2 REPLY (ответ в чужой канал)
            // =========================
            {
                sender2.send(new TextReplyBody(
                        MsgSubType.TEXT_REPLY,
                        u1, 1,
                        newsPost0Block,
                        newsPost0Hash,
                        "U2: reply to U1 News post #0 (cross-chain)"
                ), t);
            }

            // =========================
            // USER3 + доп. контакт
            // =========================
            ChainState st3 = new ChainState();
            AddBlockSender sender3 = new AddBlockSender(ws, st3, u3, bch3, TestConfig.getBlockchainPrivatKey(u3));

            sender3.send(HeaderBody.identity(u3, Ed25519Util.derivePublicKey(TestConfig.getBlockchainPrivatKey(u3)), "", HeaderBody.ALTERNATIVE, java.util.List.of()), t);
            assertTrue(st3.hasHeader());

            int u3HeaderBlock = 0;
            byte[] u3HeaderHash = st3.getHash32(u3HeaderBlock);
            assertNotNull(u3HeaderHash);

            // U1 -> U3: CONTACT
            sendConnection(sender1, st1, MsgSubType.CONNECTION_CONTACT,
                    u3, u3HeaderBlock, u3HeaderHash,
                    "U1 -> U3: CONTACT", t);

            // 6) U2 отписывается только от News
            sendConnection(sender2, st2, MsgSubType.CONNECTION_UNFOLLOW,
                    u1, newsRootBlock, newsRootHash,
                    "U2 unfollows U1 channel 'News'", t);

            assertEquals(1, countConnectionsByOwner(u2, u1),
                    "После отписки от одного канала должна остаться одна запись подписки");
            assertEquals(1, countFollowingChannels(u2),
                    "following_channels_count должен уменьшиться ровно на 1");
            assertEquals(0, countSubscribers(bch1, newsRootBlock, newsRootHash),
                    "После отписки от News у канала должен остаться 0 подписчиков");
            assertEquals(1, countSubscribers(bch1, updatesRootBlock, updatesRootHash),
                    "Подписка на Updates должна остаться");

            // 7) U1 убирает U2 из контактов (UNCONTACT)
            sendConnection(sender1, st1, MsgSubType.CONNECTION_UNCONTACT,
                    u2, u2HeaderBlock, u2HeaderHash,
                    "U1 -> U2: UNCONTACT", t);

            r.ok("IT_03 сценарий блоков + connections выполнен");

        } catch (Throwable e) {
            r.fail("IT_03 упал: " + e.getMessage());
        }

        return r.summaryLine();
    }

    /**
     * Отправка 1 блока CONNECTION.
     *
     * ВАЖНО: ConnectionBody НЕ содержит note в байтах.
     * Если нужно “описание” — логируем отдельно.
     */
    private static void sendConnection(AddBlockSender sender,
                                       ChainState st,
                                       short subType,
                                       String toLogin,
                                       int toBlockNumber,
                                       byte[] toBlockHash32,
                                       String logNote,
                                       Duration timeout) {

        if (TestConfig.DEBUG()) {
            TestLog.info("CONNECTION: subType=" + (subType & 0xFFFF)
                    + " to=" + toLogin
                    + " targetBlock=" + toBlockNumber
                    + " note=" + logNote);
        }

        var ln = st.nextLineByType(ChainState.TYPE_CONNECTION);

        sender.send(new ConnectionBody(
                ln.prevLineNumber,
                ln.prevLineHash32,
                ln.thisLineNumber,
                subType,
                toLogin,
                1,
                toBlockNumber,
                toBlockHash32
        ), timeout);
    }

    private static int countConnectionsByOwner(String login, String ownerLogin) {
        return queryInt("""
                SELECT COUNT(*)
                FROM connections_state
                WHERE login = ?
                  AND rel_type = 30
                  AND to_login = ?
                """, login, ownerLogin);
    }

    private static int countFollowingChannels(String login) {
        return queryInt("""
                SELECT following_channels_count
                FROM user_stats_state
                WHERE login = ?
                """, login);
    }

    private static int countSubscribers(String ownerBlockchainName, int rootBlockNumber, byte[] rootBlockHash) {
        return queryInt("""
                SELECT COALESCE(subscribers_count, 0)
                FROM channel_stats_state
                WHERE owner_bch_name = ?
                  AND channel_root_block_number = ?
                  AND channel_root_block_hash = ?
                """, ownerBlockchainName, rootBlockNumber, rootBlockHash);
    }

    private static int queryInt(String sql, Object... params) {
        try (Connection c = DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                Object p = params[i];
                if (p instanceof String s) {
                    ps.setString(i + 1, s);
                } else if (p instanceof Integer n) {
                    ps.setInt(i + 1, n);
                } else if (p instanceof byte[] bytes) {
                    ps.setBytes(i + 1, bytes);
                } else {
                    throw new IllegalArgumentException("Unsupported SQL param type: " + (p == null ? "null" : p.getClass()));
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("Query returned no rows: " + sql);
                }
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException("DB query failed: " + sql, e);
        }
    }
}
