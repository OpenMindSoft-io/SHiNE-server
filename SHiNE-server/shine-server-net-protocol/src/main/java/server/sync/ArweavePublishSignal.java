package server.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

/**
 * Неблокирующий мост между приёмом блока по протоколу и Arweave/Turbo publisher-ом.
 *
 * Net-protocol не зависит от archive-модуля, поэтому publisher регистрирует здесь лёгкий listener.
 * Listener обязан только поставить ссылку на уже сохранённый DataItem в свою очередь и не выполнять
 * сетевую публикацию в потоке клиента.
 */
public final class ArweavePublishSignal {
    private static final Logger log = LoggerFactory.getLogger(ArweavePublishSignal.class);

    public enum Kind {
        USER_BLOCK,
        KEY_ROTATION_CANDIDATE
    }

    public record PendingRef(Kind kind, byte[] dataItemId) {
        public PendingRef {
            if (kind == null) throw new IllegalArgumentException("kind is null");
            if (dataItemId == null || dataItemId.length != 32) {
                throw new IllegalArgumentException("dataItemId must be 32 bytes");
            }
            dataItemId = Arrays.copyOf(dataItemId, dataItemId.length);
        }

        @Override
        public byte[] dataItemId() {
            return Arrays.copyOf(dataItemId, dataItemId.length);
        }
    }

    @FunctionalInterface
    public interface Listener {
        void onPending(PendingRef item);
    }

    private static volatile Listener listener;

    private ArweavePublishSignal() {}

    public static void setListener(Listener value) {
        listener = value;
    }

    public static void clearListener() {
        listener = null;
    }

    public static void userBlockAccepted(byte[] dataItemId) {
        publish(new PendingRef(Kind.USER_BLOCK, dataItemId));
    }

    public static void keyRotationCandidateAccepted(byte[] dataItemId) {
        publish(new PendingRef(Kind.KEY_ROTATION_CANDIDATE, dataItemId));
    }

    private static void publish(PendingRef item) {
        Listener current = listener;
        if (current == null) return;
        try {
            current.onPending(item);
        } catch (RuntimeException e) {
            // Ошибка постановки в быструю очередь не должна превращать уже принятый блок в ошибку клиента:
            // arweave_publish_pending остаётся TRUE, и плановый retry подберёт его позже.
            log.warn("Cannot enqueue immediate Arweave/Turbo publish; periodic retry will keep the block pending", e);
        }
    }
}
