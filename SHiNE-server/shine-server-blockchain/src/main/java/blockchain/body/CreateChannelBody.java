package blockchain.body;

import blockchain.MsgSubType;
import blockchain.CoreRecord;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * TECH body for create channel.
 *
 * body bytes:
 *   [4]  lineCode
 *   [4]  prevLineNumber
 *   [32] prevLineHash32
 *   [4]  thisLineNumber
 *   [1]  channelNameLen
 *   [N]  channelName UTF-8
 *   [2]  channelDescriptionLen
 *   [M]  channelDescription UTF-8 (0..2048 bytes)
 *   [2]  channelTypeCode (uint16)
 *   [2]  channelTypeVersion (uint16)
 */
public final class CreateChannelBody implements BodyRecord, BodyHasLine {

    public static final short TYPE = 0;
    public static final short VER = 1;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);
    public static final short SUBTYPE = MsgSubType.TECH_CREATE_CHANNEL;

    public static final short CHANNEL_TYPE_STORIES = 0;
    public static final short CHANNEL_TYPE_PUBLIC = 1;
    public static final short CHANNEL_TYPE_PERSONAL = 100;
    public static final short CHANNEL_TYPE_GROUP = 200;
    public static final short CHANNEL_TYPE_VERSION_DEFAULT = 1;

    private static final byte[] ZERO32 = new byte[32];
    // Минимум для создания нового канала; исторические блоки 1–3 символа читаются.
    public static final int MIN_NAME_LENGTH_FOR_CREATE = 4;
    private static final int MAX_NAME_LENGTH = 32;
    public static final int MAX_DESCRIPTION_UTF8_LEN = 2048;

    private final boolean contentOnly;
    public final short subType;
    public final short version;

    public final int lineCode;
    public final int prevLineNumber;
    public final byte[] prevLineHash32;
    public final int thisLineNumber;

    public final String channelName;
    public final String channelDescription;
    public final short channelTypeCode;
    public final short channelTypeVersion;

    public CreateChannelBody(short subType, short version, byte[] bodyBytes) {
        this(subType, version, bodyBytes, null);
    }

    /** Разбор CONTENT: линия берётся из CORE, порядковый номер не подписан. */
    public CreateChannelBody(short subType, short version, byte[] bodyBytes, CoreRecord.Line line) {
        this.contentOnly = line != null;
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;

        int ver = this.version & 0xFFFF;
        if (ver != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelBody version must be 1, got=" + ver);
        }
        if ((this.subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelBody subType must be TECH_CREATE_CHANNEL(1), got=" + (this.subType & 0xFFFF));
        }
        if (bodyBytes.length < (4 + (4 + 32 + 4) + 1 + 1 + 2 + 4) - (contentOnly ? 44 : 0)) {
            throw new IllegalArgumentException("CreateChannelBody too short");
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

        int nameLen = Byte.toUnsignedInt(bb.get());
        if (nameLen <= 0) throw new IllegalArgumentException("channelNameLen is 0");
        if (bb.remaining() < nameLen + 2 + 4) {
            throw new IllegalArgumentException("CreateChannelBody tail mismatch: remaining=" + bb.remaining() + " nameLen=" + nameLen);
        }

        byte[] nameBytes = new byte[nameLen];
        bb.get(nameBytes);
        this.channelName = contentOnly ? BodyTargetSupport.decodeStrictUtf8(nameBytes, "channelName") : new String(nameBytes, StandardCharsets.UTF_8);

        int descriptionLen = Short.toUnsignedInt(bb.getShort());
        if (descriptionLen > MAX_DESCRIPTION_UTF8_LEN) {
            throw new IllegalArgumentException("channelDescription utf8 len must be <=2048");
        }
        if (bb.remaining() != descriptionLen + 4) {
            throw new IllegalArgumentException("CreateChannelBody tail mismatch: remaining=" + bb.remaining() + " descriptionLen=" + descriptionLen);
        }
        if (descriptionLen == 0) {
            this.channelDescription = "";
        } else {
            byte[] descriptionBytes = new byte[descriptionLen];
            bb.get(descriptionBytes);
            this.channelDescription = normalizeDescription(contentOnly ? BodyTargetSupport.decodeStrictUtf8(descriptionBytes, "channelDescription") : new String(descriptionBytes, StandardCharsets.UTF_8));
        }
        this.channelTypeCode = bb.getShort();
        this.channelTypeVersion = bb.getShort();
        if (bb.remaining() != 0) {
            throw new IllegalArgumentException("Unexpected tail bytes, remaining=" + bb.remaining());
        }
    }

    public CreateChannelBody(int lineCode,
                             int prevLineNumber,
                             byte[] prevLineHash32,
                             int thisLineNumber,
                             String channelName,
                             String channelDescription,
                             short channelTypeCode,
                             short channelTypeVersion) {
        this.contentOnly = false;
        Objects.requireNonNull(channelName, "channelName == null");
        if (lineCode < 0) throw new IllegalArgumentException("lineCode < 0");

        this.subType = SUBTYPE;
        this.version = VER;
        this.lineCode = lineCode;
        this.prevLineNumber = prevLineNumber;
        this.prevLineHash32 = (prevLineHash32 == null ? ZERO32 : Arrays.copyOf(prevLineHash32, 32));
        this.thisLineNumber = thisLineNumber;
        this.channelName = channelName;
        this.channelDescription = channelDescription == null ? "" : channelDescription;
        this.channelTypeCode = channelTypeCode;
        this.channelTypeVersion = channelTypeVersion;
    }

    @Override
    public CreateChannelBody check() {
        if (lineCode < 0) throw new IllegalArgumentException("lineCode < 0");
        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelBody subType must be TECH_CREATE_CHANNEL(1)");
        }

        String normalizedName = normalizeDisplayName(channelName);
        if (normalizedName.isEmpty()) throw new IllegalArgumentException("channelName is blank");
        int cpLen = normalizedName.codePointCount(0, normalizedName.length());
        if (contentOnly && normalizedName.getBytes(StandardCharsets.UTF_8).length > 255) throw new IllegalArgumentException("channelName UTF-8 too long");
        if (cpLen > MAX_NAME_LENGTH) throw new IllegalArgumentException("channelName length must be <=32");

        String normalizedDescription = normalizeDescription(channelDescription);
        byte[] descUtf8 = normalizedDescription.getBytes(StandardCharsets.UTF_8);
        if (descUtf8.length > MAX_DESCRIPTION_UTF8_LEN) {
            throw new IllegalArgumentException("channelDescription utf8 len must be <=2048");
        }

        int typeCode = Short.toUnsignedInt(channelTypeCode);
        int typeVer = Short.toUnsignedInt(channelTypeVersion);
        if (typeCode < 0 || typeCode > 0xFFFF) throw new IllegalArgumentException("channelTypeCode invalid");
        if (typeVer < 0 || typeVer > 0xFFFF) throw new IllegalArgumentException("channelTypeVersion invalid");

        if (prevLineNumber < 0) throw new IllegalArgumentException("prevLineNumber must be >=0 for CreateChannelBody");
        if (prevLineHash32 == null || prevLineHash32.length != 32) throw new IllegalArgumentException("prevLineHash32 invalid");
        if (!contentOnly && thisLineNumber <= 0) throw new IllegalArgumentException("thisLineNumber must be >=1 for CreateChannelBody");
        return this;
    }

    /**
     * Правило создания нового TECH_CREATE_CHANNEL (в отличие от чтения истории).
     * check() намеренно принимает старые каналы с именами из 1–3 символов.
     */
    public CreateChannelBody checkForCreate() {
        check();
        String normalizedName = normalizeDisplayName(channelName);
        int length = normalizedName.codePointCount(0, normalizedName.length());
        if (length < MIN_NAME_LENGTH_FOR_CREATE) {
            throw new IllegalArgumentException("channelName length must be 4..32");
        }
        return this;
    }

    private static String normalizeDisplayName(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("\\s+", " ");
    }

    private static String normalizeDescription(String value) {
        if (value == null) return "";
        return value.trim().replace("\r\n", "\n").replace('\r', '\n');
    }

    @Override
    public byte[] toBytes() {
        // Новые блоки кодируются только с именем от 4 символов.
        // Исторические блоки при чтении разбираются без повторного кодирования.
        checkForCreate();
        byte[] nameUtf8 = normalizeDisplayName(channelName).getBytes(StandardCharsets.UTF_8);
        if (nameUtf8.length == 0 || nameUtf8.length > 255) {
            throw new IllegalArgumentException("channelName utf8 len must be 1..255");
        }
        byte[] descriptionUtf8 = normalizeDescription(channelDescription).getBytes(StandardCharsets.UTF_8);
        if (descriptionUtf8.length > MAX_DESCRIPTION_UTF8_LEN) {
            throw new IllegalArgumentException("channelDescription utf8 len must be <=2048");
        }

        int cap = (contentOnly ? 0 : 44) + 1 + nameUtf8.length + 2 + descriptionUtf8.length + 4;
        ByteBuffer bb = ByteBuffer.allocate(cap).order(ByteOrder.BIG_ENDIAN);
        if (!contentOnly) {
            bb.putInt(lineCode);
            bb.putInt(prevLineNumber);
            bb.put(prevLineHash32 == null ? ZERO32 : Arrays.copyOf(prevLineHash32, 32));
            bb.putInt(thisLineNumber);
        }
        bb.put((byte) nameUtf8.length);
        bb.put(nameUtf8);
        bb.putShort((short) (descriptionUtf8.length & 0xFFFF));
        if (descriptionUtf8.length > 0) bb.put(descriptionUtf8);
        bb.putShort(channelTypeCode);
        bb.putShort(channelTypeVersion);
        return bb.array();
    }

    @Override
    public int lineCode() { return lineCode; }
    @Override
    public int prevLineBlockGlobalNumber() { return prevLineNumber; }
    @Override
    public byte[] prevLineBlockHash32() { return prevLineHash32 == null ? null : Arrays.copyOf(prevLineHash32, 32); }
    @Override
    public int lineSeq() { return thisLineNumber; }
}
