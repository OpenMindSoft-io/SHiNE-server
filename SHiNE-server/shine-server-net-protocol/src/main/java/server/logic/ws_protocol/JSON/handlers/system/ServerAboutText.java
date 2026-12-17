package server.logic.ws_protocol.JSON.handlers.system;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Публичное описание узла; читается заново, без перезапуска сервера. */
final class ServerAboutText {
    static final int MAX_BYTES = 16 * 1024;

    private ServerAboutText() {}

    static String readServerAbout(Path directory) {
        String text = read(directory.resolve("ABOUT.txt"));
        return text.isBlank() ? "" : text;
    }

    static String read(Path file) {
        try {
            if (!Files.isRegularFile(file)) return "";
            try (InputStream input = Files.newInputStream(file)) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) return "";
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            }
        } catch (IOException | SecurityException e) {
            // Отсутствие публичного описания не ломает GetServerInfo.
            return "";
        }
    }
}
