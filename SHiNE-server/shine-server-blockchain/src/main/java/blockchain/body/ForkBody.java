package blockchain.body;

import blockchain.MsgSubType;
import blockchain.CoreRecord;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * TECH_FORK body (type=0, subType=2, version=1).
 *
 * TODO: согласовать с SHiNE-protocol/Blockchain/Rotation.md и реализовать
 * переход TECH_FORK_END (0/3) → TECH_FORK (0/2) с проверкой подписей и тегов.
 * Штатная смена требует обоих событий, откат допускает отсутствие объявления,
 * восстановление без старого ключа обходится без него. До включения согласовать
 * различение двух несовместимых тел 0/2 версии 1 и добавить тесты трёх режимов.
 *
 * В Core/Data поля линии находятся в Core. Старый конструктор без Core
 * дополнительно читает префикс линии. Текущее тело Data (BigEndian):
 *   [32] parentBlockchainKey
 *   [4]  forkPointBlockNumber
 *   [32] forkPointBlockHash32
 *   [8]  forkPointTimestampMs
 *   [4]  parentTipBlockNumber
 *   [32] parentTipBlockHash32
 *   [8]  parentTipTimestampMs
 *   [4]  discardedBlocksCount
 *   [1]  reasonCode
 *   [2]  commentUtf8Length
 *   [N]  comment UTF-8 (0..1024 bytes)
 */
public final class ForkBody implements BodyRecord, BodyHasLine {

    public static final short TYPE = 0;
    public static final short VER = 1;
    public static final short SUBTYPE = MsgSubType.TECH_FORK;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);

    public static final int REASON_ROUTINE_ROTATION = 1;
    public static final int REASON_POSSIBLE_COMPROMISE = 2;
    public static final int REASON_CONFIRMED_COMPROMISE_ROLLBACK = 3;
    public static final int REASON_RECOVERY = 4;

    public static final int MAX_COMMENT_UTF8_LEN = 1024;
    private static final int LINE_PREFIX_LEN = 4 + 4 + 32 + 4;
    private static final int FIXED_PAYLOAD_LEN = 32 + 4 + 32 + 8 + 4 + 32 + 8 + 4 + 1 + 2;
    private static final int FIXED_LEN = LINE_PREFIX_LEN + FIXED_PAYLOAD_LEN;

    private final boolean contentOnly;
    public final short subType;
    public final short version;

    public final int lineCode;
    public final int prevLineNumber;
    public final byte[] prevLineHash32;
    public final int thisLineNumber;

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

    public ForkBody(short subType, short version, byte[] bodyBytes) {
        this(subType, version, bodyBytes, null);
    }

    /** Разбор CONTENT: линия берётся из CORE, порядковый номер не подписан. */
    public ForkBody(short subType, short version, byte[] bodyBytes, CoreRecord.Line line) {
        this.contentOnly = line != null;
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;

        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("ForkBody subType must be TECH_FORK(2)");
        }
        if ((version & 0xFFFF) != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("ForkBody version must be 1");
        }
        if (bodyBytes.length < FIXED_LEN - (contentOnly ? LINE_PREFIX_LEN : 0)) {
            throw new IllegalArgumentException("ForkBody too short");
        }

        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);
        if (contentOnly) {
            this.lineCode = 0;
            this.prevLineNumber = line.prevLineBlockNumber();
            this.prevLineHash32 = line.prevLineCoreHash32();
            this.thisLineNumber = BodyHasLine.UNRESOLVED_SEQUENCE;
        } else {
            this.lineCode = bb.getInt();
            this.prevLineNumber = bb.getInt();
            this.prevLineHash32 = new byte[32];
            bb.get(this.prevLineHash32);
            this.thisLineNumber = bb.getInt();
        }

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
            throw new IllegalArgumentException("ForkBody comment utf8 len must be <=1024");
        }
        if (bb.remaining() != commentLen) {
            throw new IllegalArgumentException("ForkBody tail mismatch: remaining=" + bb.remaining() + " commentLen=" + commentLen);
        }
        byte[] commentBytes = new byte[commentLen];
        bb.get(commentBytes);
        this.comment = contentOnly ? BodyTargetSupport.decodeStrictUtf8(commentBytes, "fork comment") : new String(commentBytes, StandardCharsets.UTF_8);
    }

    public ForkBody(int lineCode,
                    int prevLineNumber,
                    byte[] prevLineHash32,
                    int thisLineNumber,
                    byte[] parentBlockchainKey32,
                    int forkPointBlockNumber,
                    byte[] forkPointBlockHash32,
                    long forkPointTimestampMs,
                    int parentTipBlockNumber,
                    byte[] parentTipBlockHash32,
                    long parentTipTimestampMs,
                    int discardedBlocksCount,
                    int reasonCode,
                    String comment) {
        this.contentOnly = false;
        this.subType = SUBTYPE;
        this.version = VER;
        this.lineCode = lineCode;
        this.prevLineNumber = prevLineNumber;
        this.prevLineHash32 = copy32(prevLineHash32, "prevLineHash32");
        this.thisLineNumber = thisLineNumber;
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
    public ForkBody check() {
        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("ForkBody subType must be TECH_FORK(2)");
        }
        if ((version & 0xFFFF) != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("ForkBody version must be 1");
        }
        if (lineCode != 0) throw new IllegalArgumentException("ForkBody lineCode must be 0");
        if (prevLineNumber < 0) throw new IllegalArgumentException("prevLineNumber must be >=0");
        require32(prevLineHash32, "prevLineHash32");
        if (!contentOnly && thisLineNumber <= 0) throw new IllegalArgumentException("thisLineNumber must be >=1");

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
            throw new IllegalArgumentException("ForkBody comment utf8 len must be <=1024");
        }
        return this;
    }

    @Override
    public byte[] toBytes() {
        check();
        byte[] commentUtf8 = normalizeComment(comment).getBytes(StandardCharsets.UTF_8);
        ByteBuffer bb = ByteBuffer.allocate((contentOnly ? FIXED_PAYLOAD_LEN : FIXED_LEN) + commentUtf8.length).order(ByteOrder.BIG_ENDIAN);
        if (!contentOnly) {
            bb.putInt(lineCode);
            bb.putInt(prevLineNumber);
            bb.put(prevLineHash32);
            bb.putInt(thisLineNumber);
        }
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

    @Override public int lineCode() { return lineCode; }
    @Override public int prevLineBlockGlobalNumber() { return prevLineNumber; }
    @Override public byte[] prevLineBlockHash32() { return Arrays.copyOf(prevLineHash32, 32); }
    @Override public int lineSeq() { return thisLineNumber; }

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
