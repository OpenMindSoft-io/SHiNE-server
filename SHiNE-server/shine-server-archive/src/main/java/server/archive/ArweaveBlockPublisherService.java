package server.archive;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import shine.db.dao.BlocksDAO;
import shine.db.dao.KeyRotationCandidateBlocksDAO;
import shine.db.entities.BlockEntry;
import shine.db.entities.KeyRotationCandidateBlockEntry;
import server.sync.ArweavePublishSignal;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Серверный publisher candidate-блоков ротации; пользовательские пары ведёт браузер. */
public final class ArweaveBlockPublisherService {
    private static final Logger log = LoggerFactory.getLogger(ArweaveBlockPublisherService.class);

    private final ArweaveBlocksConfig cfg;
    private final BlocksDAO blocksDAO = BlocksDAO.getInstance();
    private final KeyRotationCandidateBlocksDAO candidateBlocksDAO = KeyRotationCandidateBlocksDAO.getInstance();
    private final TurboDataItemUploader turboUploader;

    public ArweaveBlockPublisherService(ArweaveBlocksConfig cfg) {
        cfg.validatePublisher();
        this.cfg = cfg;
        this.turboUploader = cfg.publishMode() == ArweaveBlocksConfig.PublishMode.TURBO ? new TurboDataItemUploader(cfg) : null;
    }

    /**
     * Мгновенная попытка для только что принятого DataItem. Вызывается только из фонового executor-а:
     * сетевой запрос AddBlock не ждёт результат Turbo. Если запись уже успел обработать другой цикл, это no-op.
     * При ошибке pending-флаг в БД не меняется, поэтому обычный runCycle() повторит публикацию позже.
     */
    public boolean publishAcceptedNow(ArweavePublishSignal.PendingRef pending) throws Exception {
        if (cfg.publishMode() != ArweaveBlocksConfig.PublishMode.TURBO) return false;
        byte[] id = pending.dataItemId();
        if (pending.kind() == ArweavePublishSignal.Kind.KEY_ROTATION_CANDIDATE) {
            KeyRotationCandidateBlockEntry entry = candidateBlocksDAO.getPendingArweaveByDataItemId(id);
            if (entry == null) return true;
            byte[] raw = entry.getBlockBytes();
            if (raw == null || raw.length == 0) return false;
            TurboDataItemUploader.UploadResult result = ArchiveBlockPair.publish(raw, id, turboUploader::upload);
            candidateBlocksDAO.markArweavePublished(List.of(id), System.currentTimeMillis());
            log.debug("Turbo immediately published key-rotation DataItem {} chain={} block={}",
                    result.dataItemId(), entry.getCandidateBlockchainName(), entry.getBlockNumber());
            return true;
        }
        return false;
    }

    public int runCycle() throws Exception {
        return runCycle(id -> true, id -> {});
    }

    /** Плановый retry может отфильтровать слишком свежие pending-записи и получить callback успешных id. */
    public int runRetryCycle(Predicate<byte[]> eligible, Consumer<byte[]> onPublished) throws Exception {
        return runCycle(eligible == null ? id -> true : eligible, onPublished == null ? id -> {} : onPublished);
    }

    private int runCycle(Predicate<byte[]> eligible, Consumer<byte[]> onPublished) throws Exception {
        if (cfg.publishMode() == ArweaveBlocksConfig.PublishMode.NONE) return 0;

        int maxItems = cfg.publishMaxItems();
        int attempted = 0;
        int published = 0;

        // Ротация приоритетна: пользователь уже заблокирован для обычной записи и ждёт завершения копирования.
        List<KeyRotationCandidateBlockEntry> rotationCandidates = candidateBlocksDAO.listPendingArweave(maxItems);
        rotationCandidates = rotationCandidates.stream().filter(e -> eligible.test(e.getDataItemId())).toList();
        if (!rotationCandidates.isEmpty()) {
            attempted += rotationCandidates.size();
            published += switch (cfg.publishMode()) {
                case TURBO -> publishTurboRotation(rotationCandidates, onPublished);
                case ARWEAVE -> throw new IllegalStateException("CORE/CONTENT requires Turbo");
                case NONE -> 0;
            };
        }

        // Пользовательские блоки в режиме client_only публикует браузер.
        return published;
    }

    private int publishTurboRotation(List<KeyRotationCandidateBlockEntry> candidates, Consumer<byte[]> onPublished) throws Exception {
        int published = 0;
        Exception firstFailure = null;
        for (KeyRotationCandidateBlockEntry e : candidates) {
            byte[] raw = e.getBlockBytes();
            byte[] id = e.getDataItemId();
            if (raw == null || raw.length == 0 || id == null || id.length != 32) continue;
            try {
                TurboDataItemUploader.UploadResult result = ArchiveBlockPair.publish(raw, id, turboUploader::upload);
                candidateBlocksDAO.markArweavePublished(List.of(id), System.currentTimeMillis());
                onPublished.accept(id);
                published++;
                log.debug("Turbo published key-rotation DataItem {} chain={} block={}",
                        result.dataItemId(), e.getCandidateBlockchainName(), e.getBlockNumber());
            } catch (Exception ex) {
                if (firstFailure == null) firstFailure = ex;
                log.warn("Turbo key-rotation publish failed: chain={} block={} bytes={} error={}",
                        e.getCandidateBlockchainName(), e.getBlockNumber(), raw.length, ex.getMessage());
            }
        }
        if (published > 0) log.info("Published {} SHiNE key-rotation DataItems through Turbo", published);
        if (published == 0 && firstFailure != null) throw firstFailure;
        return published;
    }

    private int publishTurbo(List<BlockEntry> candidates, Consumer<byte[]> onPublished) throws Exception {
        int published = 0;
        Exception firstFailure = null;
        for (BlockEntry e : candidates) {
            byte[] raw = e.getBlockBytes();
            byte[] id = e.getDataItemId();
            if (raw == null || raw.length == 0 || id == null || id.length != 32) continue;
            try {
                TurboDataItemUploader.UploadResult result = ArchiveBlockPair.publish(raw, id, turboUploader::upload);
                blocksDAO.markArweavePublished(List.of(id), System.currentTimeMillis());
                onPublished.accept(id);
                published++;
                log.debug("Turbo published SHiNE DataItem {} chain={} block={}", result.dataItemId(), e.getBchName(), e.getBlockNumber());
            } catch (Exception ex) {
                if (firstFailure == null) firstFailure = ex;
                log.warn("Turbo publish failed: chain={} block={} bytes={} error={}",
                        e.getBchName(), e.getBlockNumber(), raw.length, ex.getMessage());
            }
        }
        if (published > 0) log.info("Published {} SHiNE test DataItems through Turbo", published);
        if (published == 0 && firstFailure != null) throw firstFailure;
        return published;
    }

}
