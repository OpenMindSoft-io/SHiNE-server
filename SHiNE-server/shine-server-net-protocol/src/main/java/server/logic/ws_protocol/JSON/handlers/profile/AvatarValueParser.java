package server.logic.ws_protocol.JSON.handlers.profile;

import server.logic.ws_protocol.JSON.handlers.avatars.PiecesRootValidator;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Avatar v2 only. No SHA256/hex or legacy avatar tag support. */
public final class AvatarValueParser {
    private static final Pattern TAG = Pattern.compile("^<S:ava;([^>]*)>$");
    private static final Pattern AR = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private AvatarValueParser() {}
    public static Parsed parse(String rawValue) {
        String raw = String.valueOf(rawValue == null ? "" : rawValue).trim();
        Matcher tag = TAG.matcher(raw);
        if (!tag.matches()) return new Parsed("", "", 0L, false);
        Map<String, String> fields = fields(tag.group(1));
        if (!"2".equals(fields.get("v"))) return new Parsed("", "", 0L, false);
        String ar = fields.getOrDefault("ar", "").trim();
        String pr = fields.getOrDefault("pr", "").trim();
        if ((!AR.matcher(ar).matches()) || !PiecesRootValidator.valid(pr))
            return new Parsed("", "", 0L, false);
        long size;
        try { size = Long.parseLong(fields.getOrDefault("sz", "")); }
        catch (Exception e) { return new Parsed("", "", 0L, false); }
        return size > 0 ? new Parsed(ar, pr, size, true) : new Parsed("", "", 0L, false);
    }
    private static Map<String, String> fields(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) out.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
        }
        return out;
    }
    public record Parsed(String ar, String pr, long size, boolean ok) {}
}
