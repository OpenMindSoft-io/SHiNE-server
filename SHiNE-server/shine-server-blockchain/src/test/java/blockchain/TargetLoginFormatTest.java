package blockchain;

import blockchain.body.ConnectionBody;
import blockchain.body.HeaderBody;
import blockchain.body.ReactionBody;
import blockchain.body.StatusActionBody;
import blockchain.body.TextLineBody;
import blockchain.body.TextRatingBody;
import blockchain.body.TextReplyBody;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

final class TargetLoginFormatTest {

    private static final byte[] HASH = hash(7);
    private static final byte[] INITIAL_KEY = hash(11);

    @Test
    void externalTargetRoundTripKeepsHistoricalForkMetadata() {
        ReactionBody source = new ReactionBody(MsgSubType.REACTION_LIKE, "alice", 7, 42, HASH);
        ReactionBody parsed = new ReactionBody(MsgSubType.REACTION_LIKE, ReactionBody.VER, source.toBytes()).check();

        assertEquals("alice", parsed.toLogin());
        assertEquals(7, parsed.toForkNumber());
        assertEquals(42, parsed.toBlockGlobalNumber());
        assertArrayEquals(HASH, parsed.toBlockHashBytes());
        assertFalse(new String(source.toBytes()).contains("alice-007"));
    }

    @Test
    void replyIsExternalButEditReplyIsCompactOwnChainTarget() {
        TextReplyBody reply = new TextReplyBody(MsgSubType.TEXT_REPLY, "alice", 12, 11, HASH, "reply");
        TextReplyBody parsedReply = new TextReplyBody(MsgSubType.TEXT_REPLY, TextReplyBody.VER, reply.toBytes()).check();
        assertEquals("alice", parsedReply.toLogin());
        assertEquals(12, parsedReply.toForkNumber());

        TextReplyBody edit = new TextReplyBody(MsgSubType.TEXT_EDIT_REPLY, null, null, 11, HASH, "");
        TextReplyBody parsedEdit = new TextReplyBody(MsgSubType.TEXT_EDIT_REPLY, TextReplyBody.VER, edit.toBytes()).check();
        assertNull(parsedEdit.toLogin());
        assertNull(parsedEdit.toForkNumber());
        assertEquals(11, parsedEdit.toBlockGlobalNumber());
        assertArrayEquals(HASH, parsedEdit.toBlockHashBytes());
        assertTrue(edit.toBytes().length < reply.toBytes().length);
    }

    @Test
    void editPostIsCompactAndConnectionUsesRealExternalTarget() {
        TextLineBody editPost = new TextLineBody(
                0, -1, new byte[32], -1,
                MsgSubType.TEXT_EDIT_POST,
                null, null, 5, HASH, "edited"
        );
        TextLineBody parsedEditPost = new TextLineBody(MsgSubType.TEXT_EDIT_POST, TextLineBody.VER, editPost.toBytes()).check();
        assertNull(parsedEditPost.toLogin());
        assertNull(parsedEditPost.toForkNumber());
        assertEquals(5, parsedEditPost.toBlockGlobalNumber());

        ConnectionBody connection = new ConnectionBody(
                0, HASH, 1,
                MsgSubType.CONNECTION_FOLLOW,
                "alice", 3, 0, HASH
        );
        ConnectionBody parsedConnection = new ConnectionBody(MsgSubType.CONNECTION_FOLLOW, ConnectionBody.VER, connection.toBytes()).check();
        assertEquals("alice", parsedConnection.toLogin());
        assertEquals(3, parsedConnection.toForkNumber());
        assertEquals(0, parsedConnection.toBlockGlobalNumber());
        assertArrayEquals(HASH, parsedConnection.toBlockHashBytes());
    }

    @Test
    void ratingAndStatusCarryHistoricalForkNumber() {
        TextRatingBody rating = new TextRatingBody("alice", 9, 70, HASH, "5");
        TextRatingBody parsedRating = new TextRatingBody(MsgSubType.TEXT_RATING, TextRatingBody.VER, rating.toBytes()).check();
        assertEquals(9, parsedRating.toForkNumber());

        StatusActionBody status = new StatusActionBody(MsgSubType.STATUS_STARTED, "alice", 9, 77, HASH, "");
        StatusActionBody parsedStatus = new StatusActionBody(MsgSubType.STATUS_STARTED, StatusActionBody.VER, status.toBytes()).check();
        assertEquals("alice", parsedStatus.toLogin());
        assertEquals(9, parsedStatus.toForkNumber());
        assertEquals(77, parsedStatus.toBlockGlobalNumber());
    }

    @Test
    void forkZeroIsRejectedByCurrentFormat() {
        assertThrows(IllegalArgumentException.class,
                () -> new ReactionBody(MsgSubType.REACTION_LIKE, "alice", 0, 42, HASH));
    }

    @Test
    void headerCarriesInitialBlockchainKey() {
        HeaderBody source = new HeaderBody("alice", INITIAL_KEY);
        HeaderBody parsed = new HeaderBody(HeaderBody.SUBTYPE_COMPAT, HeaderBody.VER, source.toBytes()).check();
        assertEquals("alice", parsed.login);
        assertArrayEquals(INITIAL_KEY, parsed.initialBlockchainKey32);
    }

    @Test
    void namespacedHeaderRoundTripAcceptsPaidAndFreeUsers() {
        for (String login : new String[]{"alice@free", "AlexSmith@shine", "a_B@free", "abcdefghijklmnopqrstuvwxy@free"}) {
            HeaderBody source = new HeaderBody(login, INITIAL_KEY);
            HeaderBody parsed = new HeaderBody(HeaderBody.SUBTYPE_COMPAT, HeaderBody.VER, source.toBytes()).check();
            assertEquals(login, parsed.login);
            assertArrayEquals(INITIAL_KEY, parsed.initialBlockchainKey32);
        }
    }

    @Test
    void headerV10CarriesIdentityAndArbitraryLicense() {
        HeaderBody header = HeaderBody.identity("Alice@shine", INITIAL_KEY, "Лицензия 🌞", HeaderBody.PRIMARY, java.util.List.of("Bob@free"));
        HeaderBody parsed = new HeaderBody(HeaderBody.SUBTYPE_COMPAT, HeaderBody.VER, header.toBytes()).check();
        assertEquals(HeaderBody.VER, parsed.version);
        assertEquals("Лицензия 🌞", parsed.license);
        assertEquals(HeaderBody.PRIMARY, parsed.accountType);
        assertEquals(java.util.List.of("Bob@free"), parsed.previousAccounts);
        assertArrayEquals(header.toBytes(), parsed.toBytes());

        assertThrows(IllegalArgumentException.class,
                () -> new HeaderBody(HeaderBody.SUBTYPE_COMPAT, (short) 3, header.toBytes()));
        assertThrows(IllegalArgumentException.class,
                () -> HeaderBody.identity("Alice@shine", INITIAL_KEY, "x".repeat(65536), HeaderBody.PRIMARY, java.util.List.of()));
    }

    @Test
    void namespacedHeaderRejectsMalformedOrOversizedLogin() {
        for (String login : new String[]{"alice@", "@shine", "alice@@free", "alice@FREE", "alice.free@shine", "abcdefghijklmnopqrstuvwxyz@free"}) {
            assertThrows(IllegalArgumentException.class, () -> new HeaderBody(login, INITIAL_KEY), login);
        }
    }

    @Test
    void signedReferencesPreserveArbitraryLoginCaseWithoutServerSideCaseEnforcement() {
        // Адресация не зависит от регистра, но блок сохраняет выбранные автором байты.
        for (String login : new String[]{"AlexSmith@shine", "alexsmith@shine"}) {
            TextReplyBody reply = new TextReplyBody(MsgSubType.TEXT_REPLY, login, 1, 42, HASH, "тест");
            assertEquals(login, new TextReplyBody(MsgSubType.TEXT_REPLY, TextReplyBody.VER, reply.toBytes()).check().toLogin());

            ReactionBody like = new ReactionBody(MsgSubType.REACTION_LIKE, login, 1, 42, HASH);
            assertEquals(login, new ReactionBody(MsgSubType.REACTION_LIKE, ReactionBody.VER, like.toBytes()).check().toLogin());

            ConnectionBody follow = new ConnectionBody(0, HASH, 1, MsgSubType.CONNECTION_FOLLOW, login, 1, 0, HASH);
            assertEquals(login, new ConnectionBody(MsgSubType.CONNECTION_FOLLOW, ConnectionBody.VER, follow.toBytes()).check().toLogin());
        }
    }

    private static byte[] hash(int seed) {
        byte[] out = new byte[32];
        Arrays.fill(out, (byte) seed);
        return out;
    }
}
