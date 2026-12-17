package blockchain;

import org.junit.jupiter.api.Test;
import utils.crypto.Ed25519Util;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class Ans104DataItemTest {
    @Test
    void ed25519RoundTripWithTestAndChannelTags() {
        byte[] privateKey = Ed25519Util.generatePrivateKeyFromString("shine-ans104-test-key");
        byte[] owner = Ed25519Util.derivePublicKey(privateKey);
        byte[] data = "frame-v1-test".getBytes(StandardCharsets.UTF_8);
        List<Ans104DataItem.Tag> tags = List.of(
                new Ans104DataItem.Tag(ShineProtocolTags.APP_TAG_NAME, ShineProtocolTags.APP_TAG_VALUE),
                new Ans104DataItem.Tag(ShineProtocolTags.CHANNEL_TAG_NAME, "books")
        );

        byte[] message = Ans104DataItem.buildSigningMessage(owner, tags, data);
        byte[] signature = Ed25519Util.sign(message, privateKey);
        byte[] raw = Ans104DataItem.serializeEd25519(signature, owner, tags, data);

        Ans104DataItem parsed = new Ans104DataItem(raw);
        assertEquals(2, parsed.signatureType());
        assertArrayEquals(owner, parsed.owner32());
        assertArrayEquals(data, parsed.data());
        assertTrue(parsed.hasTag(ShineProtocolTags.APP_TAG_NAME, ShineProtocolTags.APP_TAG_VALUE));
        assertEquals("books", parsed.tagValue(ShineProtocolTags.CHANNEL_TAG_NAME));
        assertTrue(parsed.verifySignature());
        assertEquals(32, parsed.id32().length);
    }

    @Test
    void mutationBreaksSignature() {
        byte[] privateKey = Ed25519Util.generatePrivateKeyFromString("shine-ans104-mutation-key");
        byte[] owner = Ed25519Util.derivePublicKey(privateKey);
        byte[] data = "original".getBytes(StandardCharsets.UTF_8);
        List<Ans104DataItem.Tag> tags = List.of(new Ans104DataItem.Tag(ShineProtocolTags.APP_TAG_NAME, ShineProtocolTags.APP_TAG_VALUE));
        byte[] signature = Ed25519Util.sign(Ans104DataItem.buildSigningMessage(owner, tags, data), privateKey);
        byte[] raw = Ans104DataItem.serializeEd25519(signature, owner, tags, data);
        raw[raw.length - 1] ^= 1;
        assertFalse(new Ans104DataItem(raw).verifySignature());
    }
    @Test
    void signingMessageMatchesArbundlesTurboCompatibilityVector() {
        byte[] owner = new byte[32];
        for (int i = 0; i < owner.length; i++) owner[i] = (byte) i;
        byte[] data = "frame-v1-test".getBytes(StandardCharsets.UTF_8);
        List<Ans104DataItem.Tag> tags = List.of(
                new Ans104DataItem.Tag(ShineProtocolTags.APP_TAG_NAME, "SHiNE"),
                new Ans104DataItem.Tag(ShineProtocolTags.CHANNEL_TAG_NAME, "books")
        );

        byte[] actual = Ans104DataItem.buildSigningMessage(owner, tags, data);
        byte[] expected = hex("623af1205fac2a3dc33770cb956d9cb1b6337f202bbaf1d662d1899631146aa2f09b1360eed5c0a0abc551e7c8f72a30");
        assertArrayEquals(expected, actual);
    }

    private static byte[] hex(String value) {
        if ((value.length() & 1) != 0) throw new IllegalArgumentException("odd hex length");
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(value.charAt(i * 2), 16);
            int lo = Character.digit(value.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad hex");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

}
