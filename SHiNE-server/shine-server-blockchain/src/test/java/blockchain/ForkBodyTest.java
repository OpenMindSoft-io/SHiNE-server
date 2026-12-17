package blockchain;

import blockchain.body.ForkBody;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

final class ForkBodyTest {

    @Test
    void roundTripThroughBodyRecordParser() {
        byte[] parentKey = filled(32, 0x11);
        byte[] forkHash = filled(32, 0x22);
        byte[] tipHash = filled(32, 0x33);

        ForkBody source = new ForkBody(
                0,
                77,
                filled(32, 0x44),
                5,
                parentKey,
                120,
                forkHash,
                1_700_000_000_000L,
                137,
                tipHash,
                1_700_100_000_000L,
                17,
                ForkBody.REASON_CONFIRMED_COMPROMISE_ROLLBACK,
                "Удаляю неизвестные записи"
        ).check();

        ForkBody parsed = assertInstanceOf(
                ForkBody.class,
                BodyRecordParser.parse(ForkBody.TYPE, ForkBody.SUBTYPE, ForkBody.VER, source.toBytes())
        );

        assertEquals(0, parsed.lineCode);
        assertEquals(77, parsed.prevLineNumber);
        assertEquals(5, parsed.thisLineNumber);
        assertArrayEquals(parentKey, parsed.parentBlockchainKey32);
        assertEquals(120, parsed.forkPointBlockNumber);
        assertArrayEquals(forkHash, parsed.forkPointBlockHash32);
        assertEquals(137, parsed.parentTipBlockNumber);
        assertArrayEquals(tipHash, parsed.parentTipBlockHash32);
        assertEquals(17, parsed.discardedBlocksCount);
        assertEquals(ForkBody.REASON_CONFIRMED_COMPROMISE_ROLLBACK, parsed.reasonCode);
        assertEquals("Удаляю неизвестные записи", parsed.comment);
    }

    @Test
    void routineRotationMayDiscardNothing() {
        ForkBody body = new ForkBody(
                0,
                0,
                filled(32, 9),
                1,
                filled(32, 1),
                10,
                filled(32, 2),
                1000,
                10,
                filled(32, 2),
                1000,
                0,
                ForkBody.REASON_ROUTINE_ROTATION,
                ""
        );
        assertDoesNotThrow(body::check);
    }

    @Test
    void rejectedWhenDiscardCountDoesNotMatchForkPointAndTip() {
        ForkBody body = new ForkBody(
                0,
                0,
                filled(32, 9),
                1,
                filled(32, 1),
                10,
                filled(32, 2),
                1000,
                12,
                filled(32, 3),
                2000,
                99,
                ForkBody.REASON_POSSIBLE_COMPROMISE,
                ""
        );
        assertThrows(IllegalArgumentException.class, body::check);
    }

    private static byte[] filled(int size, int value) {
        byte[] out = new byte[size];
        Arrays.fill(out, (byte) value);
        return out;
    }
}
