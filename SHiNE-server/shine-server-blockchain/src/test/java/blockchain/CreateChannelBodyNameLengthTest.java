package blockchain;

import blockchain.body.CreateChannelBody;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

final class CreateChannelBodyNameLengthTest {

    private static CreateChannelBody newChannel(String name) {
        return new CreateChannelBody(
                0, 0, new byte[32], 1, name, "",
                CreateChannelBody.CHANNEL_TYPE_PUBLIC,
                CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT
        );
    }

    @Test
    void newChannelMustContainAtLeastFourCharacters() {
        for (String name : new String[]{"a", "ab", "abc"}) {
            CreateChannelBody body = newChannel(name);
            assertDoesNotThrow(body::check, "Исторический декодер не должен блокировать: " + name);
            assertThrows(IllegalArgumentException.class, body::checkForCreate, name);
            assertThrows(IllegalArgumentException.class, body::toBytes, name);
        }
    }

    @Test
    void fourToThirtyTwoCharactersAreAccepted() {
        for (String name : new String[]{"abcd", "tantra", "X".repeat(32)}) {
            CreateChannelBody newBody = newChannel(name);
            assertDoesNotThrow(newBody::checkForCreate, name);
            CreateChannelBody fromHistory = assertInstanceOf(
                    CreateChannelBody.class,
                    BodyRecordParser.parse(CreateChannelBody.TYPE, CreateChannelBody.SUBTYPE,
                            CreateChannelBody.VER, newBody.toBytes())
            );
            assertEquals(name, fromHistory.channelName);
        }
        assertThrows(IllegalArgumentException.class, () -> newChannel("x".repeat(33)).toBytes());
    }

    @Test
    void historicalThreeCharacterBlockStillDecodes() {
        // Байт-в-байт существующий формат, без использования сериализатора новых блоков.
        byte[] name = "abc".getBytes(StandardCharsets.UTF_8);
        ByteBuffer raw = ByteBuffer.allocate(4 + 4 + 32 + 4 + 1 + name.length + 2 + 4)
                .order(ByteOrder.BIG_ENDIAN);
        raw.putInt(0).putInt(0).put(new byte[32]).putInt(1);
        raw.put((byte) name.length).put(name);
        raw.putShort((short) 0);
        raw.putShort(CreateChannelBody.CHANNEL_TYPE_PUBLIC);
        raw.putShort(CreateChannelBody.CHANNEL_TYPE_VERSION_DEFAULT);

        CreateChannelBody parsed = assertInstanceOf(
                CreateChannelBody.class,
                BodyRecordParser.parse(CreateChannelBody.TYPE, CreateChannelBody.SUBTYPE,
                        CreateChannelBody.VER, raw.array())
        );
        assertEquals("abc", parsed.channelName);
        assertDoesNotThrow(parsed::check);
        assertThrows(IllegalArgumentException.class, parsed::checkForCreate);
    }
}
