package blockchain;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Неизменяемый бинарный Core test5511; проверка ссылок на историю выполняется отдельно. */
public final class CoreRecord {
    public static final int BASE_SIZE = 206, LINE_SIZE = 278, FRAME_CODE = 1;
    public static final int MAX_BLOCK_NUMBER = Integer.MAX_VALUE - 1024;
    public static final int PROFILE = Integer.MAX_VALUE - 2, CONNECTION = Integer.MAX_VALUE - 1, TECH = Integer.MAX_VALUE;
    public static final long FUTURE_TOLERANCE_SECONDS = 60;
    public record Line(int lineCode, int prevLineBlockNumber, byte[] prevLineCoreHash32) {
        public Line {
            if (lineCode < 0 || prevLineBlockNumber < 0 || prevLineBlockNumber > MAX_BLOCK_NUMBER)
                throw new IllegalArgumentException("Неверный номер линии/предшественника");
            prevLineCoreHash32 = ProtocolHash.copy32(prevLineCoreHash32);
        }
        @Override public byte[] prevLineCoreHash32() { return prevLineCoreHash32.clone(); }
        @Override public boolean equals(Object other) {
            return other instanceof Line l && lineCode == l.lineCode && prevLineBlockNumber == l.prevLineBlockNumber
                    && Arrays.equals(prevLineCoreHash32, l.prevLineCoreHash32);
        }
        @Override public int hashCode() {
            return 31 * (31 * lineCode + prevLineBlockNumber) + Arrays.hashCode(prevLineCoreHash32);
        }
    }
    private final byte[] prevCoreHash32, contentHash32, contentDataItemId32;
    private final int blockNumber;
    private final long timestamp;
    private final Line line;

    private final byte[] signature, previousId, previousLineId;
    public byte[] signature64() { return signature.clone(); }
    public byte[] prevCoreId32() { return previousId.clone(); }
    public byte[] prevLineCoreId32() { return previousLineId == null ? null : previousLineId.clone(); }
    public CoreRecord(byte[] prevCoreHash32, int blockNumber, long timestamp, byte[] contentHash32,
                      byte[] contentDataItemId32, Line line, byte[] signature, byte[] previousId, byte[] previousLineId) {
        if (signature.length != 64 || (line == null) != (previousLineId == null))
            throw new IllegalArgumentException("Invalid Core tail");
        this.signature = signature.clone();
        this.previousId = ProtocolHash.copy32(previousId);
        this.previousLineId = line == null ? null : ProtocolHash.copy32(previousLineId);
        if ((blockNumber == 0) != Arrays.equals(previousId, new byte[32]) ||
            (blockNumber > 0 && Arrays.equals(prevCoreHash32, new byte[32])) ||
            Arrays.equals(contentDataItemId32, new byte[32]) ||
            (line != null && (Arrays.equals(previousLineId, new byte[32]) || Arrays.equals(line.prevLineCoreHash32(), new byte[32]))))
            throw new IllegalArgumentException("Invalid Core links");
        this.prevCoreHash32 = ProtocolHash.copy32(prevCoreHash32);
        this.contentHash32 = ProtocolHash.copy32(contentHash32);
        this.contentDataItemId32 = ProtocolHash.copy32(contentDataItemId32);
        this.blockNumber = blockNumber; this.timestamp = timestamp; this.line = line;
        if (blockNumber < 0 || blockNumber > MAX_BLOCK_NUMBER || timestamp < 0)
            throw new IllegalArgumentException("Неверный номер CORE или timestamp");
        if (blockNumber == 0 && (line != null || !Arrays.equals(this.prevCoreHash32, new byte[32])))
            throw new IllegalArgumentException("Неверный genesis CORE");
        if (line != null && (line.prevLineBlockNumber() >= blockNumber ||
                (line.lineCode() > 0 && line.lineCode() <= MAX_BLOCK_NUMBER &&
                 (line.lineCode() >= blockNumber || line.prevLineBlockNumber() < line.lineCode()))))
            throw new IllegalArgumentException("Неверная ссылка линии");
    }
    public static CoreRecord parse(byte[] bytes) {
        if (bytes == null || (bytes.length != BASE_SIZE && bytes.length != LINE_SIZE))
            throw new IllegalArgumentException("CORE должен иметь 206 или 278 байт");
        ByteBuffer b = ByteBuffer.wrap(bytes);
        if (Byte.toUnsignedInt(b.get()) != FRAME_CODE) throw new IllegalArgumentException("Неверный frameCode");
        int variant = Byte.toUnsignedInt(b.get());
        if (variant != (bytes.length == BASE_SIZE ? 0 : 1)) throw new IllegalArgumentException("Invalid variant");
        byte[] prev = read32(b); int n = b.getInt(); long t = b.getLong();
        byte[] content = read32(b);
        Line line = variant == 1 ? new Line(b.getInt(), b.getInt(), read32(b)) : null;
        byte[] sig = new byte[64]; b.get(sig);
        byte[] previousId = read32(b), id = read32(b);
        return new CoreRecord(prev, n, t, content, id, line, sig, previousId, variant == 1 ? read32(b) : null);
    }
    private static byte[] read32(ByteBuffer b) { byte[] v = new byte[32]; b.get(v); return v; }
    public byte[] toBytes() {
        ByteBuffer b = ByteBuffer.allocate(line == null ? BASE_SIZE : LINE_SIZE);
        b.put((byte) FRAME_CODE).put((byte)(line == null ? 0 : 1)).put(prevCoreHash32).putInt(blockNumber).putLong(timestamp).put(contentHash32);
        if (line != null) b.putInt(line.lineCode()).putInt(line.prevLineBlockNumber()).put(line.prevLineCoreHash32());
        b.put(signature).put(previousId).put(contentDataItemId32);
        if (line != null) b.put(previousLineId);
        return b.array();
    }
    public void checkTimestamp(long nowSeconds) {
        if (nowSeconds < 0 || (timestamp > nowSeconds && timestamp - nowSeconds > FUTURE_TOLERANCE_SECONDS))
            throw new IllegalArgumentException("CORE timestamp в будущем");
    }
    public int blockNumber() { return blockNumber; }
    public long timestamp() { return timestamp; }
    public Line line() { return line; }
    public byte[] prevCoreHash32() { return prevCoreHash32.clone(); }
    public byte[] contentHash32() { return contentHash32.clone(); }
    public byte[] contentDataItemId32() { return contentDataItemId32.clone(); }
    public byte[] coreHash32() { return ProtocolHash.sha256(Arrays.copyOf(toBytes(), line == null ? 78 : 118)); }
}
