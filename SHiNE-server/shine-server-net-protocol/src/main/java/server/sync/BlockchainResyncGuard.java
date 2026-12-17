package server.sync;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;


/**
 * In-memory guard для цепочек, которые сейчас находятся в полном resync.
 *
 * Задача guard-а:
 *  - не давать обычному AddBlock писать в цепочку, пока она пересобирается;
 *  - позволять внутреннему resync-потоку безопасно вызывать тот же AddBlock-путь
 *    через thread-local bypass.
 */
public final class BlockchainResyncGuard {

    private static final Set<String> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Set<String>> BYPASS = ThreadLocal.withInitial(HashSet::new);

    private BlockchainResyncGuard() {}

    public static boolean tryBegin(String blockchainName) {
        String key = normalize(blockchainName);
        if (key == null) return false;
        return ACTIVE.add(key);
    }

    public static void end(String blockchainName) {
        String key = normalize(blockchainName);
        if (key == null) return;
        ACTIVE.remove(key);
    }

    public static boolean isBlockedForExternalAddBlock(String blockchainName) {
        String key = normalize(blockchainName);
        if (key == null) return false;
        if (isBypassed(key)) {
            return false;
        }
        return ACTIVE.contains(key);
    }

    public static <T> T withBypass(String blockchainName, ThrowingSupplier<T> supplier) throws Exception {
        String key = normalize(blockchainName);
        if (key == null) {
            return supplier.get();
        }

        Set<String> bypassSet = BYPASS.get();
        bypassSet.add(key);
        try {
            return supplier.get();
        } finally {
            bypassSet.remove(key);
            if (bypassSet.isEmpty()) {
                BYPASS.remove();
            }
        }
    }

    public static void withBypass(String blockchainName, ThrowingRunnable runnable) throws Exception {
        withBypass(blockchainName, () -> {
            runnable.run();
            return null;
        });
    }

    private static boolean isBypassed(String blockchainName) {
        return BYPASS.get().contains(blockchainName);
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String s = value.trim();
        return s.isEmpty() ? null : s;
    }

    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }
}
