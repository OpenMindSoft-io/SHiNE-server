package server.archive;

import blockchain.Ans104DataItem;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Minimal ANS-104 binary bundle writer/reader. */
public final class Ans104Bundle {
    public record Entry(byte[] id32, byte[] rawDataItem) {}

    private Ans104Bundle() {}

    public static byte[] write(List<byte[]> rawItems) {
        if (rawItems == null || rawItems.isEmpty()) throw new IllegalArgumentException("ANS-104 bundle is empty");
        if (rawItems.size() > 1_000_000) throw new IllegalArgumentException("Too many ANS-104 items");

        List<Ans104DataItem> parsed = new ArrayList<>(rawItems.size());
        long total = 32L + 64L * rawItems.size();
        for (byte[] raw : rawItems) {
            Ans104DataItem item = new Ans104DataItem(raw);
            if (!item.verifySignature()) throw new IllegalArgumentException("Invalid ANS-104 DataItem signature");
            parsed.add(item);
            total = Math.addExact(total, raw.length);
        }
        if (total > Integer.MAX_VALUE) throw new IllegalArgumentException("Bundle too large for in-memory publisher: " + total);

        ByteArrayOutputStream out = new ByteArrayOutputStream((int) total);
        out.writeBytes(uint256LE(rawItems.size()));
        for (int i = 0; i < rawItems.size(); i++) {
            out.writeBytes(uint256LE(rawItems.get(i).length));
            out.writeBytes(parsed.get(i).id32());
        }
        for (byte[] raw : rawItems) out.writeBytes(raw);
        return out.toByteArray();
    }

    public static List<Entry> read(byte[] bundle, int maxItems) {
        if (bundle == null || bundle.length < 32) throw new IllegalArgumentException("ANS-104 bundle too short");
        long countLong = readUint256AsLong(bundle, 0);
        if (countLong <= 0 || countLong > Math.max(1, maxItems)) {
            throw new IllegalArgumentException("Bad ANS-104 bundle item count: " + countLong);
        }
        int count = (int) countLong;
        long headerLong = 32L + 64L * count;
        if (headerLong > bundle.length) throw new IllegalArgumentException("ANS-104 bundle header truncated");
        int header = (int) headerLong;
        long[] sizes = new long[count];
        byte[][] ids = new byte[count][];
        int hp = 32;
        long payloadBytes = 0;
        for (int i = 0; i < count; i++) {
            sizes[i] = readUint256AsLong(bundle, hp); hp += 32;
            ids[i] = Arrays.copyOfRange(bundle, hp, hp + 32); hp += 32;
            if (sizes[i] <= 0 || sizes[i] > Integer.MAX_VALUE) throw new IllegalArgumentException("Bad DataItem size: " + sizes[i]);
            payloadBytes = Math.addExact(payloadBytes, sizes[i]);
        }
        if (headerLong + payloadBytes != bundle.length) {
            throw new IllegalArgumentException("ANS-104 bundle size mismatch: header=" + headerLong + " payload=" + payloadBytes + " actual=" + bundle.length);
        }
        List<Entry> out = new ArrayList<>(count);
        int p = header;
        for (int i = 0; i < count; i++) {
            int len = (int) sizes[i];
            byte[] raw = Arrays.copyOfRange(bundle, p, p + len);
            p += len;
            Ans104DataItem item = new Ans104DataItem(raw);
            if (!Arrays.equals(ids[i], item.id32())) throw new IllegalArgumentException("Bundle entry ID mismatch at index " + i);
            out.add(new Entry(ids[i], raw));
        }
        return out;
    }

    public static byte[] find(byte[] bundle, byte[] wantedId32, int maxItems) {
        if (wantedId32 == null || wantedId32.length != 32) throw new IllegalArgumentException("wanted ID must be 32 bytes");
        for (Entry e : read(bundle, maxItems)) {
            if (Arrays.equals(e.id32(), wantedId32)) return e.rawDataItem();
        }
        return null;
    }

    /** ANS-104 bundle integers are 32-byte unsigned little-endian values. */
    static byte[] uint256LE(long value) {
        if (value < 0) throw new IllegalArgumentException("negative uint256");
        byte[] out = new byte[32];
        long v = value;
        for (int i = 0; i < 8; i++) { out[i] = (byte) (v & 0xff); v >>>= 8; }
        return out;
    }

    static long readUint256AsLong(byte[] data, int offset) {
        if (offset < 0 || offset + 32 > data.length) throw new IllegalArgumentException("uint256 truncated");
        for (int i = offset + 8; i < offset + 32; i++) {
            if (data[i] != 0) throw new IllegalArgumentException("uint256 exceeds signed long range");
        }
        long v = 0;
        for (int i = 7; i >= 0; i--) v = (v << 8) | (data[offset + i] & 0xffL);
        if (v < 0) throw new IllegalArgumentException("uint256 exceeds signed long range");
        return v;
    }
}
