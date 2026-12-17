package server.logic.ws_protocol.JSON.handlers.channels;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Только проверка небезопасных входящих маркеров v=2 и v=3. Исходный TEXT не переписывается. */
final class AttachmentMarkerValidator {
    private static final Pattern ROOT = Pattern.compile("[1-9A-HJ-NP-Za-km-z]{32,44}");
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern TX_ID = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern MIME = Pattern.compile("(?i)[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+");
    private static final Set<String> ALLOWED = Set.of("v", "nm", "sz", "pr", "sha256", "mm", "ar");

    private AttachmentMarkerValidator() { }

    static boolean validateLeadingV2Markers(String raw) {
        String text = raw == null ? "" : raw;
        int offset = 0;
        for (int i = 0; i < 10; i++) {
            String prefix;
            if (text.startsWith("<S:att;", offset)) prefix = "<S:att;";
            else if (text.startsWith("<S:attach;", offset)) prefix = "<S:attach;";
            else if (text.startsWith("<SHiNE:attach;", offset)) prefix = "<SHiNE:attach;";
            else return true;
            int start = offset + prefix.length();
            int end = text.indexOf('>', start);
            if (end < 0 || end - start > 2048 || text.substring(start, end).contains("\n")) return false;
            String fields = text.substring(start, end);
            if (java.util.Arrays.stream(fields.split(";", -1)).anyMatch(field -> field.matches("v\\s*=\\s*0*[23]"))) {
                if (!validateFields(fields)) return false;
            }
            offset = end + 1;
            if (offset >= text.length()) return true;
            if (text.charAt(offset) != '\n') return false;
            offset++;
        }
        // Больше десяти технических тегов трактуем как недопустимые метаданные.
        return !text.startsWith("<S:att;", offset) && !text.startsWith("<S:attach;", offset)
                && !text.startsWith("<SHiNE:attach;", offset);
    }

    private static boolean canonicalDigest(String value) {
        if (!TX_ID.matcher(value).matches()) return false;
        byte[] bytes = java.util.Base64.getUrlDecoder().decode(value);
        return bytes.length == 32 && java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(value);
    }

    private static boolean validateFields(String rawFields) {
        String[] fields = rawFields.split(";", -1);
        boolean v3 = fields[0].equals("v=3");
        if (fields.length < 4 || (!v3 && !fields[0].equals("v=2"))) return false;
        Set<String> seen = new HashSet<>();
        String name = null, size = null, root = null, sha = null, mime = null, ar = null;
        for (String part : fields) {
            int index = part.indexOf('=');
            if (index <= 0 || part.indexOf('=', index + 1) >= 0) return false;
            String key = part.substring(0, index);
            String value = part.substring(index + 1);
            if (!ALLOWED.contains(key) || !seen.add(key) || value.isEmpty()) return false;
            switch (key) {
                case "v": if (!value.equals(v3 ? "3" : "2")) return false; break;
                case "nm": name = value; break;
                case "sz": size = value; break;
                case "pr": root = value; break;
                case "sha256": sha = value; break;
                case "mm": mime = value; break;
                case "ar": ar = value; break;
                default: return false;
            }
        }
        if (name == null || size == null || !seen.contains("v") || (root == null && sha == null) || (!v3 && root != null && sha != null)) return false;
        if (!size.matches("[1-9][0-9]{0,18}")) return false;
        try { if (Long.parseLong(size) < 1) return false; } catch (NumberFormatException e) { return false; }
        if (v3) {
            if (Long.parseLong(size) > 9007199254740991L) return false;
            if (root != null && !canonicalDigest(root)) return false;
            if (sha != null && !canonicalDigest(sha)) return false;
        } else {
            if (root != null && !ROOT.matcher(root).matches()) return false;
            if (sha != null && !SHA.matcher(sha).matches()) return false;
        }
        if (mime != null && (mime.length() > 127 || !MIME.matcher(mime).matches())) return false;
        if (ar == null || !TX_ID.matcher(ar).matches()) return false;

        StringBuilder decoded = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch == '%') {
                if (i + 2 >= name.length()) return false;
                String code = name.substring(i + 1, i + 3).toUpperCase(java.util.Locale.ROOT);
                ch = switch (code) {
                    case "25" -> '%'; case "3B" -> ';'; case "3D" -> '=';
                    case "3C" -> '<'; case "3E" -> '>'; default -> 0;
                };
                if (ch == 0) return false;
                i += 2;
            } else if (ch == '<' || ch == '>' || ch == '=' || ch == ';') return false;
            if (ch < 32 || ch == 127) return false;
            decoded.append(ch);
        }
        return decoded.toString().getBytes(StandardCharsets.UTF_8).length <= 255;
    }
}
