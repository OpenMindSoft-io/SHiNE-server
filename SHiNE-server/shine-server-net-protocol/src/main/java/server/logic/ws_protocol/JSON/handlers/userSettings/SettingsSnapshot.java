package server.logic.ws_protocol.JSON.handlers.userSettings;

import shine.db.entities.UserSettingEntry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

final class SettingsSnapshot {
    static final String DELETED = "SHiNe/UserSettings:Deleted/v1";

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper()
                    .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    static boolean validPins(String value) {
        try {
            var pins = JSON.readTree(value);
            if (pins == null || !pins.isArray() || pins.size() > 5) return false;
            var seen = new java.util.HashSet<String>();
            for (var pin : pins) {
                if (!pin.isTextual() || pin.asText().isBlank()
                        || !pin.asText().equals(pin.asText().trim().toLowerCase(java.util.Locale.ROOT))
                        || !seen.add(pin.asText())) return false;
            }
            return true;
        } catch (java.io.IOException invalid) {
            return false;
        }
    }

    // Подпись охватывает все поля записи. Метки удаления входят в снимок.
    static String hash(List<UserSettingEntry> rows) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        rows.stream().map(UserSettingEntry::getSignature).sorted()
                .forEach(signature -> digest.update((signature + "\n").getBytes(StandardCharsets.US_ASCII)));
        return HexFormat.of().formatHex(digest.digest());
    }
}
