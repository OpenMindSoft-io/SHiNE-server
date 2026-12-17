package server.keyrotation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Небольшой background worker, который продолжает rebuild даже если UI был закрыт. */
public final class KeyRotationRebuildScheduler {
    private static final Logger log = LoggerFactory.getLogger(KeyRotationRebuildScheduler.class);
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final KeyRotationRebuildService SERVICE = new KeyRotationRebuildService();
    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "key-rotation-rebuild");
            t.setDaemon(true);
            return t;
        }
    });

    private KeyRotationRebuildScheduler() { }

    public static void startOrLog() {
        if (!STARTED.compareAndSet(false, true)) return;
        EXECUTOR.scheduleWithFixedDelay(() -> {
            try { SERVICE.runReady(4); }
            catch (Exception e) { log.warn("Key rotation rebuild cycle failed", e); }
        }, 1, 2, TimeUnit.SECONDS);
        log.info("Key rotation rebuild scheduler started");
    }
}
