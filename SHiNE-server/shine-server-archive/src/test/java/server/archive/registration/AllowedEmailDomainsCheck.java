package server.archive.registration;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Самостоятельный офлайн-тест: javac AllowedEmailDomains.java AllowedEmailDomainsCheck.java + java. */
public final class AllowedEmailDomainsCheck {
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("shine-email-domains-test-");
        try {
            Path file = dir.resolve("allowed-email-domains.txt");
            Files.writeString(file, "# Test\n Gmail.com \nproton.me\n\n", StandardCharsets.UTF_8);
            AllowedEmailDomains allowed = AllowedEmailDomains.load(file);
            expect(allowed.permits("User@GMAIL.COM"), "case insensitive match");
            expect(allowed.permits(" user@proton.me "), "trimmed match");
            expect(!allowed.permits("user@gmail.com.evil.org"), "suffix bypass");
            expect(!allowed.permits("user@sub.gmail.com"), "subdomain bypass");
            expect(!allowed.permits("user@other.com"), "unknown domain");
            expect(!allowed.permits("user@@gmail.com"), "invalid multiple @");
            expect(!allowed.permits("@gmail.com"), "missing local part");
            expect(!allowed.permits(null), "null address");
            Files.writeString(file, "# no domains\n  \n", StandardCharsets.UTF_8);
            expectLoadFailure(file, "empty file");
            Files.writeString(file, "*.gmail.com\n", StandardCharsets.UTF_8);
            expectLoadFailure(file, "wildcard not allowed");
            Files.writeString(file, "gmail.com\ninvalid_domain\n", StandardCharsets.UTF_8);
            expectLoadFailure(file, "invalid line not ignored");
            Files.delete(file);
            expectLoadFailure(file, "missing file");
            System.out.println("PASS: allowed email domains, strict matching, fail-closed");
        } finally {
            try (var files = Files.list(dir)) { files.forEach(path -> {try {Files.deleteIfExists(path);}catch(Exception ex){throw new RuntimeException(ex);}}); }
            Files.deleteIfExists(dir);
        }
    }

    private static void expect(boolean condition, String scenario) {
        if (!condition) throw new AssertionError(scenario);
    }
    private static void expectLoadFailure(Path file, String scenario) throws Exception {
        try {
            AllowedEmailDomains.load(file);
            throw new AssertionError("Invalid allowlist accepted: " + scenario);
        } catch (java.io.IOException expected) { }
    }
}
