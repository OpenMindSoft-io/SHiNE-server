package sync.codec;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import sync.util.Base58Util;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class ShineUsersCodecStarsTest {
    private static void u64(ByteArrayOutputStream out, long n) {
        for (int i = 0; i < 8; i++) out.write((int)(n >>> (8 * i)) & 255);
    }
    private static void str(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        out.write(bytes.length); out.writeBytes(bytes);
    }
    @Test void userSupportReadsAmountStarsThenTarget() {
        var out = new ByteArrayOutputStream();
        out.write(9); str(out, "alice@ns"); str(out, "bob@ns");
        u64(out, 5_000_000); u64(out, 75); out.write(2);
        u64(out, 10); out.writeBytes(new byte[32]); u64(out, 12); out.writeBytes(new byte[32]);
        var instruction = new ObjectMapper().createObjectNode();
        instruction.put("programId", "test_program");
        instruction.put("data", Base58Util.encode(out.toByteArray()));
        var parsed = ShineUsersCodec.parseShineUsersInstruction(instruction, "test_program");
        assertNotNull(parsed);
        assertEquals(ShineUsersCodec.TxKind.SUPPORT_USER, parsed.kind());
    }
    @Test void daoSupportReadsStarsAmount() {
        var out = new ByteArrayOutputStream();
        out.write(10); str(out, "alice@ns"); u64(out, 5_000_000); u64(out, 75);
        var instruction = new ObjectMapper().createObjectNode();
        instruction.put("programId", "test_program");
        instruction.put("data", Base58Util.encode(out.toByteArray()));
        var parsed = ShineUsersCodec.parseShineUsersInstruction(instruction, "test_program");
        assertEquals(ShineUsersCodec.TxKind.SUPPORT_DAO, parsed.kind());
    }
    @Test void onlyV2StarsCountersAreAccepted() {
        byte[] raw = new byte[105];
        raw[7] = 80; raw[80] = 1; raw[81] = 75;
        assertThrows(IllegalArgumentException.class, () -> ShineUsersCodec.parseSupportStats(raw));
        raw[80] = 2;
        var stats = ShineUsersCodec.parseSupportStats(raw);
        assertEquals(75L, stats.supportSent());
    }
}
