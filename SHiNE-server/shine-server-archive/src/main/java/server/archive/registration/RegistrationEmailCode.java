package server.archive.registration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Одноразовый код не сохраняется в открытом виде и не попадает в журнал. */
final class RegistrationEmailCode {
    private static final SecureRandom RANDOM = new SecureRandom();
    private RegistrationEmailCode() {}

    static String generate() {
        return String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    }

    static byte[] hash(String challengeId, String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest((challengeId + ":" + code).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static boolean matches(byte[] expectedHash, String challengeId, String submitted) {
        return submitted != null && submitted.matches("[0-9]{6}") &&
                MessageDigest.isEqual(expectedHash, hash(challengeId, submitted));
    }
}
