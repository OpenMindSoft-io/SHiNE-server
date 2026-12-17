package blockchain.body;

import blockchain.MsgSubType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/** Смысловое тело CONTENT v1; структурные связи хранятся только в CORE. */
public final class ForkContentBody implements BodyRecord {

    public static final short TYPE = 0;
    public static final short VER = 1;
    public static final short SUBTYPE = MsgSubType.TECH_FORK;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);

    public static final int REASON_ROUTINE_ROTATION = 1;
    public static final int REASON_POSSIBLE_COMPROMISE = 2;
    public static final int REASON_CONFIRMED_COMPROMISE_ROLLBACK = 3;
    public static final int REASON_RECOVERY = 4;

    public static final int MAX_COMMENT_UTF8_LEN = 1024;
    private static final int FIXED_PAYLOAD_LEN = 32 + 4 + 32 + 8 + 4 + 32 + 8 + 4 + 1 + 2;
    private static final int FIXED_LEN = FIXED_PAYLOAD_LEN;

    public final short subType;
    public final short version;


    public final byte[] parentBlockchainKey32;
    public final int forkPointBlockNumber;
    public final byte[] forkPointBlockHash32;
    public final long forkPointTimestampMs;
    public final int parentTipBlockNumber;
    public final byte[] parentTipBlockHash32;
    public final long parentTipTimestampMs;
    public final int discardedBlocksCount;
    public final int reasonCode;
    public final String comment;

    public ForkContentBody(short subType, short version, byte[] bodyBytes) {
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;

        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("ForkContentBody subType must be TECH_FORK(2)");
        }
        if ((version & 0xFFFF) != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("ForkContentBody version must be 1");
        }
        if (bodyBytes.length < FIXED_LEN) {
            throw new IllegalArgumentException("ForkContentBody too short");
        }

        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);

        this.parentBlockchainKey32 = new byte[32];
        bb.get(this.parentBlockchainKey32);
        this.forkPointBlockNumber = bb.getInt();
        this.forkPointBlockHash32 = new byte[32];
        bb.get(this.forkPointBlockHash32);
        this.forkPointTimestampMs = bb.getLong();
        this.parentTipBlockNumber = bb.getInt();
        this.parentTipBlockHash32 = new byte[32];
        bb.get(this.parentTipBlockHash32);
        this.parentTipTimestampMs = bb.getLong();
        this.discardedBlocksCount = bb.getInt();
        this.reasonCode = Byte.toUnsignedInt(bb.get());
        int commentLen = Short.toUnsignedInt(bb.getShort());
        if (commentLen > MAX_COMMENT_UTF8_LEN) {
            throw new IllegalArgumentException("ForkContentBody comment utf8 len must be <=1024");
        }
        if (bb.remaining() != commentLen) {
            throw new IllegalArgumentException("ForkContentBody tail mismatch: remaining=" + bb.remaining() + " commentLen=" + commentLen);
        }
        byte[] commentBytes = new byte[commentLen];
        bb.get(commentBytes);
        this.comment = BodyTargetSupport.decodeStrictUtf8(commentBytes, "fork comment");
    }

    public ForkContentBody(byte[] parentBlockchainKey32,
                    int forkPointBlockNumber,
                    byte[] forkPointBlockHash32,
                    long forkPointTimestampMs,
                    int parentTipBlockNumber,
                    byte[] parentTipBlockHash32,
                    long parentTipTimestampMs,
                    int discardedBlocksCount,
                    int reasonCode,
                    String comment) {
        this.subType = SUBTYPE;
        this.version = VER;
        this.parentBlockchainKey32 = copy32(parentBlockchainKey32, "parentBlockchainKey32");
        this.forkPointBlockNumber = forkPointBlockNumber;
        this.forkPointBlockHash32 = copy32(forkPointBlockHash32, "forkPointBlockHash32");
        this.forkPointTimestampMs = forkPointTimestampMs;
        this.parentTipBlockNumber = parentTipBlockNumber;
        this.parentTipBlockHash32 = copy32(parentTipBlockHash32, "parentTipBlockHash32");
        this.parentTipTimestampMs = parentTipTimestampMs;
        this.discardedBlocksCount = discardedBlocksCount;
        this.reasonCode = reasonCode;
        this.comment = normalizeComment(comment);
    }

    @Override
    public ForkContentBody check() {
        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("ForkContentBody subType must be TECH_FORK(2)");
        }
        if ((version & 0xFFFF) != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("ForkContentBody version must be 1");
        }

        require32(parentBlockchainKey32, "parentBlockchainKey32");
        require32(forkPointBlockHash32, "forkPointBlockHash32");
        require32(parentTipBlockHash32, "parentTipBlockHash32");
        if (forkPointBlockNumber < 0) throw new IllegalArgumentException("forkPointBlockNumber < 0");
        if (parentTipBlockNumber < forkPointBlockNumber) {
            throw new IllegalArgumentException("parentTipBlockNumber < forkPointBlockNumber");
        }
        if (forkPointTimestampMs < 0) throw new IllegalArgumentException("forkPointTimestampMs < 0");
        if (parentTipTimestampMs < 0) throw new IllegalArgumentException("parentTipTimestampMs < 0");
        int expectedDiscarded = parentTipBlockNumber - forkPointBlockNumber;
        if (discardedBlocksCount != expectedDiscarded) {
            throw new IllegalArgumentException("discardedBlocksCount must equal parentTipBlockNumber - forkPointBlockNumber");
        }
        if (!isReasonSupported(reasonCode)) {
            throw new IllegalArgumentException("Unsupported fork reasonCode=" + reasonCode);
        }
        byte[] commentUtf8 = normalizeComment(comment).getBytes(StandardCharsets.UTF_8);
        if (commentUtf8.length > MAX_COMMENT_UTF8_LEN) {
            throw new IllegalArgumentException("ForkContentBody comment utf8 len must be <=1024");
        }
        return this;
    }

    @Override
    public byte[] toBytes() {
        check();
        byte[] commentUtf8 = normalizeComment(comment).getBytes(StandardCharsets.UTF_8);
        ByteBuffer bb = ByteBuffer.allocate(FIXED_LEN + commentUtf8.length).order(ByteOrder.BIG_ENDIAN);
        bb.put(parentBlockchainKey32);
        bb.putInt(forkPointBlockNumber);
        bb.put(forkPointBlockHash32);
        bb.putLong(forkPointTimestampMs);
        bb.putInt(parentTipBlockNumber);
        bb.put(parentTipBlockHash32);
        bb.putLong(parentTipTimestampMs);
        bb.putInt(discardedBlocksCount);
        bb.put((byte) reasonCode);
        bb.putShort((short) commentUtf8.length);
        bb.put(commentUtf8);
        return bb.array();
    }


    public static boolean isReasonSupported(int code) {
        return code == REASON_ROUTINE_ROTATION
                || code == REASON_POSSIBLE_COMPROMISE
                || code == REASON_CONFIRMED_COMPROMISE_ROLLBACK
                || code == REASON_RECOVERY;
    }

    private static byte[] copy32(byte[] value, String name) {
        require32(value, name);
        return Arrays.copyOf(value, 32);
    }

    private static void require32(byte[] value, String name) {
        if (value == null || value.length != 32) {
            throw new IllegalArgumentException(name + " must be 32 bytes");
        }
    }

    private static String normalizeComment(String value) {
        if (value == null) return "";
        return value.trim().replace("\r\n", "\n").replace('\r', '\n');
    }
}
