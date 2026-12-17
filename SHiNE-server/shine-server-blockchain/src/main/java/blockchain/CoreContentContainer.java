package blockchain;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Внутренний block_bytes: u32 BE размер CORE, затем два исходных ANS-104. Не DataItem. */
public final class CoreContentContainer {
    private CoreContentContainer() {}
    public static final int MAX_CORE_ITEM_BYTES = 65994;
    public static final int MAX_CONTAINER_BYTES = 4 + MAX_CORE_ITEM_BYTES + Ans104DataItem.MAX_DATA_ITEM_BYTES;
    private static final int MIN_ITEM_BYTES = 116;

    public record Parts(Ans104DataItem core, Ans104DataItem content) {}

    public static Parts unpack(byte[] bytes) {
        if (bytes == null || bytes.length < 4 + 2 * MIN_ITEM_BYTES || bytes.length > MAX_CONTAINER_BYTES)
            throw new IllegalArgumentException("Неверная длина контейнера CORE/CONTENT");
        long n = Integer.toUnsignedLong(ByteBuffer.wrap(bytes).getInt());
        long rest = bytes.length - 4L - n;
        checkLengths(n, rest);
        int end = 4 + (int) n;
        return new Parts(new Ans104DataItem(Arrays.copyOfRange(bytes, 4, end)),
                new Ans104DataItem(Arrays.copyOfRange(bytes, end, bytes.length)));
    }

    public static byte[] pack(Ans104DataItem core, Ans104DataItem content) {
        byte[] c = core.rawBytes(), p = content.rawBytes();
        checkLengths(c.length, p.length);
        return ByteBuffer.allocate(4 + c.length + p.length).putInt(c.length).put(c).put(p).array();
    }

    private static void checkLengths(long core, long content) {
        if (core < MIN_ITEM_BYTES || core > MAX_CORE_ITEM_BYTES || content < MIN_ITEM_BYTES || content > Ans104DataItem.MAX_DATA_ITEM_BYTES)
            throw new IllegalArgumentException("Неверная длина CORE/CONTENT DataItem");
    }
}
