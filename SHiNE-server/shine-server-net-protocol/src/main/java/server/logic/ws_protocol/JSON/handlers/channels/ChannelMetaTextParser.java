package server.logic.ws_protocol.JSON.handlers.channels;

import server.logic.ws_protocol.JSON.handlers.avatars.PiecesRootValidator;
import java.util.HashMap;
import java.util.Map;

public final class ChannelMetaTextParser {
    public static final int MAX_TITLE_CHARS = 50;
    public static final int MAX_DESCRIPTION_CHARS = 250;
    private static final String LEGACY_PREFIX = "<SHiNE:";
    private static final String SHORT_PREFIX = "<S:";

    private ChannelMetaTextParser() {}

    public static Parsed parseStrict(String rawText, String fallbackTitle) {
        String text = String.valueOf(rawText == null ? "" : rawText);
        String title = "";
        String avaAr = "";
        String avaPr = "";
        long avaSize = 0L;
        boolean seenTitle = false;
        boolean seenAvatar = false;

        int offset = 0;
        while (startsWithTagPrefix(text, offset)) {
            int end = text.indexOf('>', offset);
            if (end < 0) throw new IllegalArgumentException("bad_channel_meta_tag");
            int prefixLength = tagPrefixLength(text, offset);
            String body = text.substring(offset + prefixLength, end);
            if (body.startsWith("title;")) {
                if (seenTitle) throw new IllegalArgumentException("duplicate_channel_meta_title");
                seenTitle = true;
                title = parseTitleTag(body);
            } else if (body.startsWith("avatar;") || body.startsWith("ava;")) {
                if (seenAvatar) throw new IllegalArgumentException("duplicate_channel_meta_avatar");
                seenAvatar = true;
                // Old SHA/hex avatars are not supported. Ignore just the avatar, not the whole channel.
                // Otherwise rebuilding the index from an old channel block would remove that channel.
                if (!body.matches("(?:ava|avatar);v=1;.*")) {
                    Avatar avatar = parseAvatarTag(body);
                    avaAr = avatar.ar;
                    avaPr = avatar.pr;
                    avaSize = avatar.size;
                }
            } else {
                throw new IllegalArgumentException("unknown_channel_meta_tag");
            }
            offset = end + 1;
            if (offset < text.length() && text.charAt(offset) == '\n') offset += 1;
        }

        String description = text.substring(offset).trim();
        if (countCodePoints(description) > MAX_DESCRIPTION_CHARS) {
            throw new IllegalArgumentException("channel_meta_description_too_long");
        }

        String cleanTitle = title.isBlank() ? String.valueOf(fallbackTitle == null ? "" : fallbackTitle).trim() : title.trim();
        validateTitle(cleanTitle);

        return new Parsed(cleanTitle, description, avaAr, avaPr, avaSize);
    }

    private static String parseTitleTag(String body) {
        String prefix = "title;v=1;";
        if (!body.startsWith(prefix)) throw new IllegalArgumentException("bad_channel_meta_title");
        String title = body.substring(prefix.length()).trim();
        validateTitle(title);
        return title;
    }

    private static Avatar parseAvatarTag(String body) {
        String rawFields = body.startsWith("ava;")
                ? body.substring("ava;".length())
                : body.substring("avatar;".length());
        Map<String, String> fields = parseFields(rawFields);
        if (!"2".equals(fields.get("v"))) throw new IllegalArgumentException("bad_channel_meta_avatar_version");
        String ar = String.valueOf(fields.getOrDefault("ar", "")).trim();
        String pr = String.valueOf(fields.getOrDefault("pr", "")).trim();
        String sizeRaw = String.valueOf(fields.containsKey("sz") ? fields.get("sz") : fields.getOrDefault("size", "")).trim();
        if (!ar.isEmpty() && !ar.matches("^[A-Za-z0-9_-]{43}$")) throw new IllegalArgumentException("bad_channel_meta_avatar_ar");
        if (!PiecesRootValidator.valid(pr)) throw new IllegalArgumentException("bad_channel_meta_avatar_pr");
        long size;
        try {
            size = Long.parseLong(sizeRaw);
        } catch (Exception e) {
            throw new IllegalArgumentException("bad_channel_meta_avatar_size");
        }
        if (size <= 0L) throw new IllegalArgumentException("bad_channel_meta_avatar_size");
        return new Avatar(ar, pr, size);
    }

    private static boolean startsWithTagPrefix(String text, int offset) {
        return text.startsWith(LEGACY_PREFIX, offset) || text.startsWith(SHORT_PREFIX, offset);
    }

    private static int tagPrefixLength(String text, int offset) {
        if (text.startsWith(LEGACY_PREFIX, offset)) return LEGACY_PREFIX.length();
        if (text.startsWith(SHORT_PREFIX, offset)) return SHORT_PREFIX.length();
        return 0;
    }

    private static Map<String, String> parseFields(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String part : String.valueOf(raw == null ? "" : raw).split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String key = part.substring(0, eq).trim();
            String value = part.substring(eq + 1).trim();
            if (!key.isEmpty()) out.put(key, value);
        }
        return out;
    }

    private static void validateTitle(String title) {
        String value = String.valueOf(title == null ? "" : title);
        if (value.indexOf('<') >= 0 || value.indexOf('>') >= 0 || value.indexOf(';') >= 0
                || value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("bad_channel_meta_title_chars");
        }
        if (countCodePoints(value) > MAX_TITLE_CHARS) {
            throw new IllegalArgumentException("channel_meta_title_too_long");
        }
    }

    private static int countCodePoints(String value) {
        return String.valueOf(value == null ? "" : value).codePointCount(0, String.valueOf(value == null ? "" : value).length());
    }

    private record Avatar(String ar, String pr, long size) {}

    public record Parsed(String title, String description, String avaAr, String avaPr, long avaSize) {}
}
