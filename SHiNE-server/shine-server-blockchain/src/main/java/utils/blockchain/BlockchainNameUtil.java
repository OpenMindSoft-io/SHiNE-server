package utils.blockchain;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Canonical physical fork name helper: login-NNN, forks are limited to 001..999. */
public final class BlockchainNameUtil {
    private static final Pattern SUFFIX = Pattern.compile("^(.*)-(\\d{3})$");
    public static final int MIN_FORK_NUMBER = 1;
    public static final int MAX_FORK_NUMBER = 999;

    private BlockchainNameUtil() {}

    public static String loginFromBlockchainName(String blockchainName) {
        Matcher m = matcher(blockchainName);
        return m == null ? null : m.group(1);
    }

    public static Integer forkNumberFromBlockchainName(String blockchainName) {
        Matcher m = matcher(blockchainName);
        if (m == null) return null;
        int fork = Integer.parseInt(m.group(2));
        return fork >= MIN_FORK_NUMBER && fork <= MAX_FORK_NUMBER ? fork : null;
    }

    public static boolean isBlockchainNameMatchesLogin(String blockchainName, String login) {
        if (login == null || login.isBlank()) return false;
        String extracted = loginFromBlockchainName(blockchainName);
        return extracted != null && Objects.equals(extracted, login.trim());
    }

    public static String blockchainName(String login, int forkNumber) {
        if (login == null || login.isBlank()) throw new IllegalArgumentException("login is blank");
        if (forkNumber < MIN_FORK_NUMBER || forkNumber > MAX_FORK_NUMBER) {
            throw new IllegalArgumentException("forkNumber must be 1..999");
        }
        return login.trim() + "-" + String.format("%03d", forkNumber);
    }

    private static Matcher matcher(String blockchainName) {
        if (blockchainName == null) return null;
        String s = blockchainName.trim();
        if (s.isEmpty()) return null;
        Matcher m = SUFFIX.matcher(s);
        if (!m.matches() || m.group(1).isBlank()) return null;
        try {
            int fork = Integer.parseInt(m.group(2));
            return fork >= MIN_FORK_NUMBER && fork <= MAX_FORK_NUMBER ? m : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
