package sync.service;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import sync.util.Base58Util;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import static org.junit.jupiter.api.Assertions.*;

class SupportHistoryIndexerTest {
    private static void str(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.write(bytes.length);
        out.writeBytes(bytes);
    }
    private static void u64(ByteArrayOutputStream out, long value) {
        for (int i=0;i<8;i++) out.write((int)(value >>> (8*i)) & 255);
    }
    private static final String PROGRAM = "SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6";
    private static final String MEMO = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr";
    private static final String OTHER = "Evi1Program11111111111111111111111111111111";
    private static final String SYSTEM = "11111111111111111111111111111111";
    private static final String EVENT = "SHINE_STARS_V1|USER|alice@ns|bob@ns|5000000|75|67|8";

    /** Транзакция с инструкциями верхнего уровня (programId → data) и пустыми логами. */
    private static ObjectNode tx(String... programAndData) {
        ObjectNode tx = new ObjectMapper().createObjectNode();
        tx.putObject("meta").putArray("logMessages");
        ArrayNode instructions = tx.putObject("transaction").putObject("message").putArray("instructions");
        for (int i = 0; i < programAndData.length; i += 2) {
            instructions.addObject().put("programId", programAndData[i]).put("data", programAndData[i + 1]);
        }
        return tx;
    }
    private static ArrayNode logs(ObjectNode tx) {
        return (ArrayNode) tx.path("meta").path("logMessages");
    }
    private static String aliceToBob() {
        var out = new ByteArrayOutputStream();
        out.write(9); str(out, "alice@ns"); str(out, "bob@ns");
        u64(out, 5000000); u64(out, 75); out.write(0);
        return Base58Util.encode(out.toByteArray());
    }

    @Test void confirmedStarsEventIsRequiredAndMatchesAmounts() {
        ObjectNode tx = tx(PROGRAM, aliceToBob());
        logs(tx).add("Program " + PROGRAM + " invoke [1]")
                // Перевод через System Program внутри shine_users не сбивает глубину вызова.
                .add("Program " + SYSTEM + " invoke [2]")
                .add("Program " + SYSTEM + " success")
                .add("Program log: " + EVENT)
                .add("Program " + PROGRAM + " consumed 4000 of 200000 compute units")
                .add("Program " + PROGRAM + " success");
        assertEquals(1, SupportHistoryIndexer.decodeTransaction(tx, PROGRAM).size());
        logs(tx).removeAll();
        assertThrows(IllegalArgumentException.class,
                () -> SupportHistoryIndexer.decodeTransaction(tx, PROGRAM));
    }

    @Test void starsEventsPrintedByOtherProgramsAreIgnored() {
        ObjectNode tx = tx(PROGRAM, aliceToBob(), MEMO, "", OTHER, "");
        logs(tx).add("Program " + PROGRAM + " invoke [1]")
                .add("Program log: " + EVENT)
                .add("Program " + PROGRAM + " success")
                // Memo с текстом события и чужая программа, печатающая точную строку события,
                // раньше давали «лишнее» событие и останавливали индексатор.
                .add("Program " + MEMO + " invoke [1]")
                .add("Program log: Memo (len 52): \"" + EVENT + "\"")
                .add("Program " + MEMO + " success")
                .add("Program " + OTHER + " invoke [1]")
                .add("Program log: SHINE_STARS_V1|USER|mallory@ns|bob@ns|5000000|75|67|8")
                .add("Program " + OTHER + " success");
        var events = SupportHistoryIndexer.decodeTransaction(tx, PROGRAM);
        assertEquals(1, events.size());
        assertEquals("alice@ns", events.get(0).sender());
    }

    @Test void shineUsersCalledViaCpiIsIgnored() {
        ObjectNode tx = tx(OTHER, "");
        logs(tx).add("Program " + OTHER + " invoke [1]")
                // Поддельная строка выхода из программы не должна сдвигать стек вызовов.
                .add("Program log: success")
                .add("Program " + PROGRAM + " invoke [2]")
                .add("Program log: " + EVENT)
                .add("Program " + PROGRAM + " success")
                .add("Program " + OTHER + " success");
        assertTrue(SupportHistoryIndexer.decodeTransaction(tx, PROGRAM).isEmpty());
    }

    @Test void legacyDonateWithoutStarsIsNotIndexed() {
        var out = new ByteArrayOutputStream();
        out.write(9); str(out, "alice@ns"); str(out, "bob@ns");
        u64(out, 5000000); out.write(0); // old protocol lacked star cents
        ObjectNode tx = tx(PROGRAM, Base58Util.encode(out.toByteArray()));
        logs(tx).add("Program " + PROGRAM + " invoke [1]")
                .add("Program log: Legacy donation")
                .add("Program " + PROGRAM + " success");
        assertTrue(SupportHistoryIndexer.decodeTransaction(tx, PROGRAM).isEmpty());
    }

    @Test void userSplitAndMessageHash() {
        var out = new ByteArrayOutputStream();
        out.write(9); str(out, "alice@namespace"); str(out, "bob@namespace"); u64(out, 1000); u64(out, 75);
        out.write(2); u64(out, 11); out.writeBytes(new byte[32]); u64(out, 19);
        byte[] hash = new byte[32]; hash[0] = 42; out.writeBytes(hash);
        var event = SupportHistoryIndexer.decodeInstruction(out.toByteArray(), 3);
        assertEquals("1000", event.amount().toString());
        assertEquals("900", event.recipientAmount().toString());
        assertEquals("100", event.inflowAmount().toString());
        assertEquals("8", event.daoStars().toString());
        assertEquals("67", event.recipientStars().toString());
        assertEquals("19", event.messageNumber());
        assertEquals(HexFormat.of().formatHex(hash), event.messageHash());
        assertEquals(3, event.index());
    }
    @Test void directDaoNoFee() {
        var out = new ByteArrayOutputStream(); out.write(10); str(out,"alice@ns"); u64(out, 12345); u64(out, 75);
        var event = SupportHistoryIndexer.decodeInstruction(out.toByteArray(), 0);
        assertEquals(BigInteger.valueOf(12345), event.inflowAmount());
        assertEquals(BigInteger.ZERO, event.recipientAmount());
        assertNull(event.recipient());
    }
    @Test void malformedIsRejected() {
        var out = new ByteArrayOutputStream(); out.write(9); str(out,"alice@ns");str(out,"alice@ns");u64(out,100);u64(out,75);
        out.write(0);
        assertThrows(IllegalArgumentException.class, () -> SupportHistoryIndexer.decodeInstruction(out.toByteArray(),0));
    }
    @Test void unsignedU64Preserved() {
        var out = new ByteArrayOutputStream();out.write(10);str(out,"alice@ns");u64(out,-1L);u64(out,75);
        assertEquals("18446744073709551615", SupportHistoryIndexer.decodeInstruction(out.toByteArray(),0).amount().toString());
    }

    @Test void userStatsIncrementsUseFullSentAndReceived() {
        var out = new ByteArrayOutputStream();
        out.write(9); str(out, "Alice@NS"); str(out, "Bob@NS"); u64(out, 1000); u64(out, 75); out.write(0);
        var event = SupportHistoryIndexer.decodeInstruction(out.toByteArray(), 1);
        var deltas = SupportHistoryIndexer.userStatsIncrements(event);
        assertEquals(2, deltas.size());
        assertEquals("Alice@NS", deltas.get(0).login());
        assertEquals(BigInteger.valueOf(75), deltas.get(0).sent());
        assertEquals(BigInteger.ZERO, deltas.get(0).received());
        assertEquals("Bob@NS", deltas.get(1).login());
        assertEquals(BigInteger.valueOf(75), deltas.get(1).received());
        assertEquals(BigInteger.ZERO, deltas.get(1).direct());
    }
    @Test void daoIncrementsOnlyDirectCounter() {
        var out = new ByteArrayOutputStream();
        out.write(10); str(out, "Alice@NS"); u64(out, 500); u64(out, 75);
        var deltas = SupportHistoryIndexer.userStatsIncrements(
                SupportHistoryIndexer.decodeInstruction(out.toByteArray(), 0));
        assertEquals(1, deltas.size());
        assertEquals(BigInteger.ZERO, deltas.get(0).sent());
        assertEquals(BigInteger.ZERO, deltas.get(0).received());
        assertEquals(BigInteger.valueOf(75), deltas.get(0).direct());
    }
}
