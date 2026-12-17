package server.archive.registration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Список разрешённых доменов для бесплатной регистрации; читается при старте Java-сервера. */
public final class AllowedEmailDomains {
    // Обычные ASCII-домены (в том числе punycode), без масок, пробелов и URL.
    private static final Pattern DOMAIN = Pattern.compile(
            "(?=.{1,253}$)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+");
    private final Set<String> domains;

    private AllowedEmailDomains(Set<String> domains) {
        this.domains = Set.copyOf(domains);
    }

    /** Ошибки чтения, пустой или неверный список — ошибка запуска регистрации (fail-closed). */
    public static AllowedEmailDomains load(Path file) throws IOException {
        if (!Files.isRegularFile(file))
            throw new IOException("Email domain allowlist is missing: " + file.toAbsolutePath());
        Set<String> result = new HashSet<>();
        int lineNumber = 0;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            lineNumber++;
            String domain = line.strip().toLowerCase(Locale.ROOT);
            if (domain.isEmpty() || domain.startsWith("#")) continue;
            if (!DOMAIN.matcher(domain).matches())
                throw new IOException("Invalid allowed email domain at " + file + ":" + lineNumber);
            result.add(domain);
        }
        if (result.isEmpty())
            throw new IOException("Email domain allowlist is empty: " + file.toAbsolutePath());
        return new AllowedEmailDomains(result);
    }

    /** Сопоставление строго по части после одного символа @, без wildcard и суффиксов. */
    public boolean permits(String email) {
        if (email == null) return false;
        String value = email.strip().toLowerCase(Locale.ROOT);
        int at = value.indexOf('@');
        if (at <= 0 || at != value.lastIndexOf('@')) return false;
        return domains.contains(value.substring(at + 1));
    }
}
