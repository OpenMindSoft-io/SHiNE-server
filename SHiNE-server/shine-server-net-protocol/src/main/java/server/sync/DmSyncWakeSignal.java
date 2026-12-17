package server.sync;

import java.util.concurrent.atomic.AtomicBoolean;

public final class DmSyncWakeSignal {
    private static final AtomicBoolean REQUESTED = new AtomicBoolean(false);

    private DmSyncWakeSignal() {}

    public static void request() {
        REQUESTED.set(true);
    }

    public static boolean consume() {
        return REQUESTED.getAndSet(false);
    }
}
