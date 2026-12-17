package shine.db;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class KeyEncodingUtilTest {

    @Test
    void explicitBase58DecodingHandlesAmbiguous43CharacterKey() {
        // Эта строка Base58 одновременно декодируется как Base64 в 32 байта.
        String stored = "nACToH83CofeRTiuqPaGyBTnmCxyHdo4XNJpXPUW3pL";
        String expected = "C5GJQ98JYrx6GCTAVVo4k0e0/r3Hz50SVEBtgM5E4/k=";

        assertNotEquals(expected, KeyEncodingUtil.normalizeKeyToBase64_32(stored));
        assertEquals(expected, KeyEncodingUtil.base58KeyToBase64_32(stored));
    }
}
