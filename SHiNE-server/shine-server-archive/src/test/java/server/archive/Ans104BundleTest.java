package server.archive;

import blockchain.Ans104DataItem;
import org.junit.jupiter.api.Test;
import utils.crypto.Ed25519Util;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class Ans104BundleTest {
    @Test
    void writeReadAndFindPreserveExactDataItems() {
        byte[] a = item("a");
        byte[] b = item("b");
        byte[] bundle = Ans104Bundle.write(List.of(a, b));

        List<Ans104Bundle.Entry> entries = Ans104Bundle.read(bundle, 10);
        assertEquals(2, entries.size());
        assertArrayEquals(a, entries.get(0).rawDataItem());
        assertArrayEquals(b, entries.get(1).rawDataItem());

        byte[] bId = new Ans104DataItem(b).id32();
        assertArrayEquals(b, Ans104Bundle.find(bundle, bId, 10));
    }

    private static byte[] item(String payload) {
        byte[] privateKey = Ed25519Util.generatePrivateKeyFromString("bundle-" + payload);
        byte[] owner = Ed25519Util.derivePublicKey(privateKey);
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        List<Ans104DataItem.Tag> tags = List.of(new Ans104DataItem.Tag(blockchain.ShineProtocolTags.APP_TAG_NAME, blockchain.ShineProtocolTags.APP_TAG_VALUE));
        byte[] signature = Ed25519Util.sign(Ans104DataItem.buildSigningMessage(owner, tags, data), privateKey);
        return Ans104DataItem.serializeEd25519(signature, owner, tags, data);
    }
}
