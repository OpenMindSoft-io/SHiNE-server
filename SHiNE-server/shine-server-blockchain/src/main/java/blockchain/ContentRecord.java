package blockchain;

import java.nio.ByteBuffer;
import java.util.Objects;

/** Бинарный CONTENT v1. Неизвестные типы разбираются как raw envelope. */
public final class ContentRecord {
    public static final int CONTENT_CODE = 1, HEADER_SIZE = 7;
    // Верхняя граница payload; полный ANS-104 дополнительно ограничен собственным лимитом.
    public static final int MAX_PAYLOAD_SIZE = Ans104DataItem.MAX_DATA_ITEM_BYTES - 117;
    private final int type, subType, version;
    private final byte[] body;
    public ContentRecord(int type, int subType, int version, byte[] body) {
        if ((type & ~0xffff) != 0 || (subType & ~0xffff) != 0 || (version & ~0xffff) != 0)
            throw new IllegalArgumentException("Ожидается uint16");
        Objects.requireNonNull(body);
        if (body.length > MAX_PAYLOAD_SIZE - HEADER_SIZE - 32) throw new IllegalArgumentException("CONTENT слишком большой");
        this.type = type; this.subType = subType; this.version = version; this.body = body.clone();
    }
    public static ContentRecord parse(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER_SIZE + 32 || bytes.length > MAX_PAYLOAD_SIZE)
            throw new IllegalArgumentException("Неверная длина CONTENT");
        ByteBuffer b = ByteBuffer.wrap(bytes);
        if (Byte.toUnsignedInt(b.get()) != CONTENT_CODE) throw new IllegalArgumentException("Неверный contentCode");
        int t = Short.toUnsignedInt(b.getShort()), s = Short.toUnsignedInt(b.getShort()), v = Short.toUnsignedInt(b.getShort());
        byte[] body = new byte[b.remaining() - 32]; b.get(body);
        return new ContentRecord(t, s, v, body);
    }
    /** Data prefix only. The back reference is verified separately. */
    public byte[] toBytes() { return ByteBuffer.allocate(HEADER_SIZE + body.length).put((byte) CONTENT_CODE)
            .putShort((short) type).putShort((short) subType).putShort((short) version).put(body).array(); }
    public int type() { return type; }
    public int subType() { return subType; }
    public int version() { return version; }
    public byte[] bodyBytes() { return body.clone(); }
    public byte[] contentHash32() { return ProtocolHash.sha256(toBytes()); }
}
