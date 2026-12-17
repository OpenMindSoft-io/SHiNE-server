package server.archive;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ArweaveBlockSyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(ArweaveBlockSyncScheduler.class);
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static ScheduledExecutorService executor;
    private ArweaveBlockSyncScheduler() {}

    public static void startOrLog() {
        ArweaveBlocksConfig cfg;
        try { cfg = ArweaveBlocksConfig.load(); }
        catch (Exception e) { log.error("Cannot read Arweave block sync config", e); return; }
        if (!cfg.syncEnabled()) { log.info("Arweave user-block sync disabled"); return; }
        if (!STARTED.compareAndSet(false,true)) return;
        try {
            ArweaveBlockSyncService service = new ArweaveBlockSyncService(cfg);
            // Один поток намеренно сериализует полный discovery и быстрые retry уже найденных DataItem.
            executor = Executors.newSingleThreadScheduledExecutor(r -> { Thread t=new Thread(r,"shine-arweave-block-sync");t.setDaemon(true);return t; });
            Runnable task=()->{try{service.runCycle();}catch(Exception e){log.error("Arweave block sync cycle failed",e);}};
            Runnable retryTask=()->{try{service.runRetryCycle();}catch(Exception e){log.error("Arweave block fast retry failed",e);}};
            executor.scheduleWithFixedDelay(task,0,cfg.syncIntervalMinutes(),TimeUnit.MINUTES);
            executor.scheduleWithFixedDelay(retryTask,cfg.syncLocationRetrySeconds(),cfg.syncLocationRetrySeconds(),TimeUnit.SECONDS);
            log.info("Arweave user-block sync enabled: interval={}m locationRetry={}s gateway={} turboApi={}",
                    cfg.syncIntervalMinutes(),cfg.syncLocationRetrySeconds(),cfg.syncGateway(),cfg.syncTurboApiBase());
        } catch (Exception e) { STARTED.set(false); log.error("Arweave user-block sync failed to start",e); }
    }
    public static void close(){ScheduledExecutorService e=executor;if(e!=null)e.shutdownNow();}
}
