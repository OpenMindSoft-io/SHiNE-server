package server.archive;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.sync.ArweavePublishSignal;

import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Publisher с двумя путями доставки:
 * Серверный Turbo publisher обслуживает candidate-блоки ротации ключей.
 * Пользовательские CORE/CONTENT в режиме client_only загружает браузер.
 */
public final class ArweaveBlockPublisherScheduler {
    private static final Logger log = LoggerFactory.getLogger(ArweaveBlockPublisherScheduler.class);
    private static final long RETRY_MIN_PENDING_AGE_MS = 60_000L;
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean IMMEDIATE_DRAIN_SCHEDULED = new AtomicBoolean(false);
    private static final ConcurrentLinkedQueue<ArweavePublishSignal.PendingRef> IMMEDIATE_QUEUE = new ConcurrentLinkedQueue<>();
    private static final ConcurrentHashMap<String, Long> PENDING_SINCE_MS = new ConcurrentHashMap<>();

    private static ScheduledExecutorService executor;
    private static ArweaveBlockPublisherService service;
    private static ArweaveBlocksConfig config;

    private ArweaveBlockPublisherScheduler() {}

    public static void startOrLog() {
        ArweaveBlocksConfig cfg;
        try { cfg = ArweaveBlocksConfig.load(); cfg.validatePublisher(); }
        catch (Exception e) { log.error("Cannot read/validate Arweave block publisher config", e); return; }
        if (!cfg.publishEnabled()) { log.info("Arweave user-block publisher disabled (mode=none)"); return; }
        if (!STARTED.compareAndSet(false,true)) return;
        try {
            config = cfg;
            service = new ArweaveBlockPublisherService(cfg);
            executor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "shine-arweave-block-publisher"); t.setDaemon(true); return t;
            });

            if (cfg.publishMode() == ArweaveBlocksConfig.PublishMode.TURBO) {
                ArweavePublishSignal.setListener(ArweaveBlockPublisherScheduler::enqueueImmediateTurboPublish);
            }

            Runnable retryTask = () -> {
                try {
                    if (config.publishMode() == ArweaveBlocksConfig.PublishMode.TURBO) {
                        long nowMs = System.currentTimeMillis();
                        service.runRetryCycle(
                                id -> isOldEnoughForRetry(id, nowMs),
                                id -> PENDING_SINCE_MS.remove(idKey(id))
                        );
                    } else {
                        service.runCycle();
                    }
                } catch (Exception e) {
                    log.error("Arweave block publish retry cycle failed", e);
                }
            };
            long retryInitialDelayMinutes = cfg.publishMode() == ArweaveBlocksConfig.PublishMode.TURBO
                    ? cfg.publishIntervalMinutes()
                    : 0L;
            executor.scheduleWithFixedDelay(retryTask, retryInitialDelayMinutes, cfg.publishIntervalMinutes(), TimeUnit.MINUTES);
            log.info("Arweave user-block publisher enabled: mode={} immediateTurbo={} retryInterval={}m retryMinAge={}s",
                    cfg.publishMode(), cfg.publishMode() == ArweaveBlocksConfig.PublishMode.TURBO,
                    cfg.publishIntervalMinutes(), RETRY_MIN_PENDING_AGE_MS / 1000L);
        } catch (Exception e) {
            ArweavePublishSignal.clearListener();
            STARTED.set(false);
            log.error("Arweave user-block publisher failed to start", e);
        }
    }

    private static void enqueueImmediateTurboPublish(ArweavePublishSignal.PendingRef item) {
        if (!STARTED.get() || config == null || config.publishMode() != ArweaveBlocksConfig.PublishMode.TURBO) return;
        PENDING_SINCE_MS.putIfAbsent(idKey(item.dataItemId()), System.currentTimeMillis());
        IMMEDIATE_QUEUE.offer(item);
        scheduleImmediateDrain();
    }

    private static boolean isOldEnoughForRetry(byte[] dataItemId, long nowMs) {
        Long pendingSince = PENDING_SINCE_MS.get(idKey(dataItemId));
        // Нет записи в памяти => pending пережил старт процесса и уже считается зависшим.
        return pendingSince == null || nowMs - pendingSince >= RETRY_MIN_PENDING_AGE_MS;
    }

    private static String idKey(byte[] dataItemId) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(dataItemId);
    }

    private static void scheduleImmediateDrain() {
        ScheduledExecutorService currentExecutor = executor;
        if (currentExecutor == null || currentExecutor.isShutdown()) return;
        if (!IMMEDIATE_DRAIN_SCHEDULED.compareAndSet(false, true)) return;
        try {
            currentExecutor.execute(ArweaveBlockPublisherScheduler::drainImmediateQueue);
        } catch (RuntimeException e) {
            IMMEDIATE_DRAIN_SCHEDULED.set(false);
            throw e;
        }
    }

    private static void drainImmediateQueue() {
        try {
            ArweavePublishSignal.PendingRef item;
            while ((item = IMMEDIATE_QUEUE.poll()) != null) {
                try {
                    boolean resolved = service.publishAcceptedNow(item);
                    if (resolved) PENDING_SINCE_MS.remove(idKey(item.dataItemId()));
                } catch (Exception e) {
                    // Turbo недоступен: не держим поток клиента и не молотим всю очередь одной и той же ошибкой.
                    // Все элементы уже надёжно лежат в БД с pending=TRUE; плановый цикл подберёт их после min-age.
                    log.warn("Immediate Turbo publish failed; pending blocks will be retried by the periodic cycle: {}", e.getMessage());
                    IMMEDIATE_QUEUE.clear();
                    break;
                }
            }
        } finally {
            IMMEDIATE_DRAIN_SCHEDULED.set(false);
            if (!IMMEDIATE_QUEUE.isEmpty()) scheduleImmediateDrain();
        }
    }

    public static void close() {
        ArweavePublishSignal.clearListener();
        IMMEDIATE_QUEUE.clear();
        PENDING_SINCE_MS.clear();
        IMMEDIATE_DRAIN_SCHEDULED.set(false);
        ScheduledExecutorService e = executor;
        executor = null;
        service = null;
        config = null;
        STARTED.set(false);
        if (e != null) e.shutdownNow();
    }
}
