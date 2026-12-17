package server.logic.ws_protocol.JSON.handlers.system;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerAboutTextTest {
    @TempDir Path temp;

    @Test void readsPublicTextAgainAfterEdit() throws Exception {
        Path file = temp.resolve("ABOUT.txt");
        assertEquals("", ServerAboutText.readServerAbout(temp));
        Files.writeString(file, "OpenMindSoft LLC (Georgia)\nhttps://example.org/", StandardCharsets.UTF_8);
        assertEquals("OpenMindSoft LLC (Georgia)\nhttps://example.org/", ServerAboutText.readServerAbout(temp));
        Files.writeString(file, "Другой сервер", StandardCharsets.UTF_8);
        assertEquals("Другой сервер", ServerAboutText.readServerAbout(temp));
    }

    @Test void rejectsOversizeInvalidUtf8AndDirectories() throws Exception {
        Path file = temp.resolve("ABOUT.txt");
        Files.write(file, new byte[ServerAboutText.MAX_BYTES + 1]);
        assertEquals("", ServerAboutText.readServerAbout(temp));
        Files.write(file, new byte[]{(byte) 0xC3, 0x28});
        assertEquals("", ServerAboutText.readServerAbout(temp));
        assertEquals("", ServerAboutText.read(temp));
    }
    @Test void readsOnlyAboutAndIgnoresLegacyReadmes() throws Exception {
        Files.writeString(temp.resolve("README.en.txt"), "Old English");
        Files.writeString(temp.resolve("README.ru.txt"), "Старый текст");
        assertEquals("", ServerAboutText.readServerAbout(temp));
        Files.writeString(temp.resolve("ABOUT.txt"), "OpenMindSoft LLC (Georgia)");
        assertEquals("OpenMindSoft LLC (Georgia)", ServerAboutText.readServerAbout(temp));
        Files.writeString(temp.resolve("ABOUT.txt"), "   ");
        assertEquals("", ServerAboutText.readServerAbout(temp));
    }
}
