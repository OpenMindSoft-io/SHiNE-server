package blockchain;

import blockchain.body.HeaderBody;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

final class LegacyHeaderV2Test {
    private static final byte[] KEY = new byte[32];

    static {
        KEY[0] = 1;
    }

    private static byte[] body(String license, boolean fixedCc0) {
        byte[] login = "test1@shine".getBytes(StandardCharsets.UTF_8);
        byte[] licenseBytes = license.getBytes(StandardCharsets.UTF_8);
        byte[] field = fixedCc0 ? "license:CC0-1.0".getBytes(StandardCharsets.US_ASCII)
                : ByteBuffer.allocate(1 + licenseBytes.length).put((byte) licenseBytes.length).put(licenseBytes).array();
        return ByteBuffer.allocate(5 + 1 + login.length + field.length + 32)
                .put("SHiNE".getBytes(StandardCharsets.US_ASCII)).put((byte) login.length)
                .put(login).put(field).put(KEY).array();
    }

    @Test
    void acceptsHistoricalV2WithArbitraryLicenseAndPreservesBytes() {
        for (String license : new String[]{"", "CC0-1.0", "Любой текст 🌞"}) {
            byte[] raw = body(license, false);
            HeaderBody parsed = new HeaderBody((short) 0, HeaderBody.LEGACY_VER, raw);
            assertEquals(license, parsed.license);
            assertNull(parsed.accountType);
            assertArrayEquals(raw, parsed.toBytes());
        }
        byte[] historicalCc0 = body("CC0-1.0", true);
        HeaderBody parsedCc0 = new HeaderBody((short) 0, HeaderBody.LEGACY_VER, historicalCc0);
        assertEquals("CC0-1.0", parsedCc0.license);
        assertArrayEquals(historicalCc0, parsedCc0.toBytes());
        assertEquals(HeaderBody.VER, new HeaderBody("new@shine", KEY).version);
    }

    @Test
    void rejectsMalformedHistoricalLicenseLength() {
        byte[] raw = body("text", false);
        raw[5 + 1 + "test1@shine".length()] = 5;
        assertThrows(IllegalArgumentException.class, () -> new HeaderBody((short) 0, HeaderBody.LEGACY_VER, raw));
    }
}
