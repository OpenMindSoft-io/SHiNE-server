package blockchain.body;

import blockchain.MsgSubType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Смысловое тело CONTENT v1; структурные связи хранятся только в CORE. */
public final class CreateChannelContentBody implements BodyRecord {

    public static final short TYPE = 0;
    public static final short VER = 1;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);
    public static final short SUBTYPE = MsgSubType.TECH_CREATE_CHANNEL;

    public static final short CHANNEL_TYPE_STORIES = 0;
    public static final short CHANNEL_TYPE_PUBLIC = 1;
    public static final short CHANNEL_TYPE_PERSONAL = 100;
    public static final short CHANNEL_TYPE_GROUP = 200;
    public static final short CHANNEL_TYPE_VERSION_DEFAULT = 1;

    // Минимум для создания нового канала; исторические блоки 1–3 символа читаются.
    public static final int MIN_NAME_LENGTH_FOR_CREATE = 4;
    private static final int MAX_NAME_LENGTH = 32;
    public static final int MAX_DESCRIPTION_UTF8_LEN = 2048;

    public final short subType;
    public final short version;


    public final String channelName;
    public final String channelDescription;
    public final short channelTypeCode;
    public final short channelTypeVersion;

    public CreateChannelContentBody(short subType, short version, byte[] bodyBytes) {
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;

        int ver = this.version & 0xFFFF;
        if (ver != (VER & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelContentBody version must be 1, got=" + ver);
        }
        if ((this.subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelContentBody subType must be TECH_CREATE_CHANNEL(1), got=" + (this.subType & 0xFFFF));
        }
        if (bodyBytes.length < 1 + 1 + 2 + 4) {
            throw new IllegalArgumentException("CreateChannelContentBody too short");
        }

        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);

        int nameLen = Byte.toUnsignedInt(bb.get());
        if (nameLen <= 0) throw new IllegalArgumentException("channelNameLen is 0");
        if (bb.remaining() < nameLen + 2 + 4) {
            throw new IllegalArgumentException("CreateChannelContentBody tail mismatch: remaining=" + bb.remaining() + " nameLen=" + nameLen);
        }

        byte[] nameBytes = new byte[nameLen];
        bb.get(nameBytes);
        this.channelName = BodyTargetSupport.decodeStrictUtf8(nameBytes, "channelName");

        int descriptionLen = Short.toUnsignedInt(bb.getShort());
        if (descriptionLen > MAX_DESCRIPTION_UTF8_LEN) {
            throw new IllegalArgumentException("channelDescription utf8 len must be <=2048");
        }
        if (bb.remaining() != descriptionLen + 4) {
            throw new IllegalArgumentException("CreateChannelContentBody tail mismatch: remaining=" + bb.remaining() + " descriptionLen=" + descriptionLen);
        }
        if (descriptionLen == 0) {
            this.channelDescription = "";
        } else {
            byte[] descriptionBytes = new byte[descriptionLen];
            bb.get(descriptionBytes);
            this.channelDescription = normalizeDescription(BodyTargetSupport.decodeStrictUtf8(descriptionBytes, "channelDescription"));
        }
        this.channelTypeCode = bb.getShort();
        this.channelTypeVersion = bb.getShort();
        if (bb.remaining() != 0) {
            throw new IllegalArgumentException("Unexpected tail bytes, remaining=" + bb.remaining());
        }
    }

    public CreateChannelContentBody(String channelName,
                             String channelDescription,
                             short channelTypeCode,
                             short channelTypeVersion) {
        Objects.requireNonNull(channelName, "channelName == null");

        this.subType = SUBTYPE;
        this.version = VER;
        this.channelName = channelName;
        this.channelDescription = channelDescription == null ? "" : channelDescription;
        this.channelTypeCode = channelTypeCode;
        this.channelTypeVersion = channelTypeVersion;
    }

    @Override
    public CreateChannelContentBody check() {
        if ((subType & 0xFFFF) != (SUBTYPE & 0xFFFF)) {
            throw new IllegalArgumentException("CreateChannelContentBody subType must be TECH_CREATE_CHANNEL(1)");
        }

        String normalizedName = normalizeDisplayName(channelName);
        if (normalizedName.isEmpty()) throw new IllegalArgumentException("channelName is blank");
        int cpLen = normalizedName.codePointCount(0, normalizedName.length());
        if (normalizedName.getBytes(StandardCharsets.UTF_8).length > 255) throw new IllegalArgumentException("channelName UTF-8 too long");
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

        return this;
    }

    /**
     * Правило создания нового TECH_CREATE_CHANNEL (в отличие от чтения истории).
     * check() намеренно принимает старые каналы с именами из 1–3 символов.
     */
    public CreateChannelContentBody checkForCreate() {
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

        int cap = 1 + nameUtf8.length + 2 + descriptionUtf8.length + 4;
        ByteBuffer bb = ByteBuffer.allocate(cap).order(ByteOrder.BIG_ENDIAN);
        bb.put((byte) nameUtf8.length);
        bb.put(nameUtf8);
        bb.putShort((short) (descriptionUtf8.length & 0xFFFF));
        if (descriptionUtf8.length > 0) bb.put(descriptionUtf8);
        bb.putShort(channelTypeCode);
        bb.putShort(channelTypeVersion);
        return bb.array();
    }

}
