package server.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import shine.db.entities.DmDeliveryStateEntry;
import utils.config.AppConfig;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Пятисекундный воркер повторной доставки DM получателю. */
public final class PeriodicDmDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(PeriodicDmDeliveryService.class);
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final ScheduledExecutorService SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(daemonThreadFactory("dm-worker-dispatcher"));
    private static final ThreadPoolExecutor DELIVERY_EXECUTOR = new ThreadPoolExecutor(
            4, 4, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(500),
            daemonThreadFactory("dm-delivery"), new ThreadPoolExecutor.DiscardPolicy());

    private PeriodicDmDeliveryService() {}

    public static void startOrLog() {
        if (!isEnabled()) {
            log.info("DM delivery worker disabled by dm.delivery.enabled=false");
            return;
        }
        if (!STARTED.compareAndSet(false, true)) return;
        long pollSeconds = configLong("dm.worker.pollSeconds", 5L, 1L, 60L);
        SCHEDULER.scheduleWithFixedDelay(
                PeriodicDmDeliveryService::tickSafe, 0L, pollSeconds, TimeUnit.SECONDS);
        log.info("DM delivery worker scheduled every {} seconds", pollSeconds);
    }

    private static void tickSafe() {
        try {
            int limit = (int) configLong("dm.worker.dueLimit", 100L, 1L, 1000L);
            for (DmDeliveryStateEntry row : DmDeliveryCoordinator.listDue(limit)) {
                DELIVERY_EXECUTOR.execute(() -> DmDeliveryCoordinator.processDueEntry(row));
            }
        } catch (Exception e) {
            log.error("DM delivery dispatcher failed", e);
        }
    }

    private static boolean isEnabled() {
        String raw = AppConfig.getInstance().getParam("dm.delivery.enabled");
        return raw == null || raw.isBlank() || Boolean.parseBoolean(raw.trim());
    }

    private static long configLong(String key, long defaultValue, long min, long max) {
        String raw = AppConfig.getInstance().getParam(key);
        if (raw == null || raw.isBlank()) return defaultValue;
        try { return Math.max(min, Math.min(max, Long.parseLong(raw.trim()))); }
        catch (Exception ignored) { return defaultValue; }
    }

    private static ThreadFactory daemonThreadFactory(String prefix) {
        return new ThreadFactory() {
            private int sequence;
            @Override public synchronized Thread newThread(Runnable r) {
                Thread t = new Thread(r, prefix + "-" + (++sequence));
                t.setDaemon(true);
                return t;
            }
        };
    }
}
