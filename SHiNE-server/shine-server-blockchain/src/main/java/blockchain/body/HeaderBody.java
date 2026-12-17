package blockchain.body;

import utils.config.ShineSignatureConstants;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * HEADER 1.0 — TECH type=0, subType=0, version=1.
 * Historical version=2 is decoded for stored blocks and Arweave import only.
 *
 * bodyBytes (BigEndian):
 * [TAG_LEN] tag ASCII; [1] login length; [N] login UTF-8;
 * [1] accountType (0 alternative / 1 primary / 2 organization / 3 bot / 4 AI);
 * [2+N] previous accounts CSV for Primary only;
 * [2] license length (uint16 BE); [M] license UTF-8; [32] initial blockchain key.
 */
public final class HeaderBody implements BodyRecord {
    public static final short TYPE = 0;
    public static final short VER = 1;
    public static final short LEGACY_VER = 2;
    public static final String DEFAULT_LICENSE = "public-content-license-grant:I grant rights to use all public materials of this and subsequent blocks of my SHiNE user blockchain, including files and other data identified in those blocks as an integral part thereof in accordance with the SHiNE Standards, under the following licenses, to the extent of the rights I am authorized to grant. Each license applies to subsequent publications until I accept a new version of that license by digitally signing a dedicated license-update block in my SHiNE user blockchain in accordance with the SHiNE Standards. Previously granted rights remain in effect. Licenses:CC-BY-NC-4.0/sha256:41003d4a74749c0220e33dd415042164b5a1093ed401f36277234f772d22d3d0/arweave:Xtym3vUAyt7OgFBINBh1ene-5360Ah76c6D-O9ywxVE;SHiNE-CDL-1.0/sha256:d54064909ae72fe1321fef52d5ff9b0bc2d94b51e53373b1d1b125d7b7bccd12/arweave:Q6mC26N5J1I2oudliGa-e-TTKjoQLigpXh7yH9EXjro";
    public static final int ALTERNATIVE = 0, PRIMARY = 1, ORGANIZATION = 2, BOT = 3, AI = 4;
    public static final short SUBTYPE_COMPAT = 0;
    public static final String TAG = ShineSignatureConstants.BLOCKCHAIN_HEADER_TAG;

    private static final byte[] TAG_ASCII = TAG.getBytes(StandardCharsets.US_ASCII);
    private static final int TAG_LEN = TAG_ASCII.length;
    private static final byte[] LEGACY_CC0 = "license:CC0-1.0".getBytes(StandardCharsets.US_ASCII);

    public final short subType;
    public final short version;
    public final String tag;
    public final String login;
    public final byte[] initialBlockchainKey32;
    public final Integer accountType;
    public final List<String> previousAccounts;
    public final String license;
    private final boolean legacyCc0Encoding;

    public HeaderBody(short subType, short version, byte[] bodyBytes) {
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;
        if ((subType & 0xFFFF) != SUBTYPE_COMPAT) throw new IllegalArgumentException("HeaderBody subType must be 0");
        if (version != VER && version != LEGACY_VER) throw new IllegalArgumentException("Bad HEADER version");
        if (bodyBytes.length < TAG_LEN + 1 + 1 + 1 + 32) throw new IllegalArgumentException("HeaderBody too short");

        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);
        byte[] tagBytes = new byte[TAG_LEN];
        bb.get(tagBytes);
        this.tag = new String(tagBytes, StandardCharsets.US_ASCII);
        if (!TAG.equals(tag)) throw new IllegalArgumentException("Bad tag: " + tag);

        int loginLen = Byte.toUnsignedInt(bb.get());
        if (loginLen == 0 || bb.remaining() < loginLen + (version == VER ? 35 : 33)) throw new IllegalArgumentException("Bad HEADER login length");
        byte[] loginBytes = new byte[loginLen];
        bb.get(loginBytes);
        this.login = BodyTargetSupport.decodeStrictUtf8(loginBytes, "HEADER login");

        List<String> parsedPrevious;
        if (version == LEGACY_VER) {
            this.accountType = null;
            parsedPrevious = List.of();
            int fieldLength = bb.remaining() - 32;
            if (fieldLength < 1 || fieldLength > 256) throw new IllegalArgumentException("Bad legacy HEADER license length");
            byte[] field = new byte[fieldLength];
            bb.get(field);
            this.legacyCc0Encoding = Arrays.equals(field, LEGACY_CC0);
            if (legacyCc0Encoding) {
                this.license = "CC0-1.0";
            } else {
                int size = Byte.toUnsignedInt(field[0]);
                if (fieldLength != size + 1) throw new IllegalArgumentException("Bad legacy HEADER license length");
                this.license = BodyTargetSupport.decodeStrictUtf8(Arrays.copyOfRange(field, 1, fieldLength), "HEADER license");
            }
        } else {
            this.legacyCc0Encoding = false;
            this.accountType = Byte.toUnsignedInt(bb.get());
            if (accountType == PRIMARY) {
                if (bb.remaining() < 36) throw new IllegalArgumentException("Truncated HEADER previous accounts");
                int size = Short.toUnsignedInt(bb.getShort());
                if (size > bb.remaining() - 34) throw new IllegalArgumentException("Bad HEADER previous accounts length");
                byte[] previous = new byte[size];
                bb.get(previous);
                String csv = BodyTargetSupport.decodeStrictUtf8(previous, "HEADER previous accounts");
                parsedPrevious = csv.isEmpty() ? List.of() : List.of(csv.split(",", -1));
            } else if (accountType >= ALTERNATIVE && accountType <= AI) {
                parsedPrevious = List.of();
            } else {
                throw new IllegalArgumentException("Bad HEADER account type");
            }
            int licenseSize = Short.toUnsignedInt(bb.getShort());
            if (bb.remaining() != licenseSize + 32) throw new IllegalArgumentException("Bad HEADER license length");
            byte[] licenseBytes = new byte[licenseSize];
            bb.get(licenseBytes);
            this.license = BodyTargetSupport.decodeStrictUtf8(licenseBytes, "HEADER license");
        }
        this.previousAccounts = parsedPrevious;

        this.initialBlockchainKey32 = new byte[32];
        bb.get(initialBlockchainKey32);
        if (bb.hasRemaining()) throw new IllegalArgumentException("Unexpected HeaderBody tail");
        check();
    }

    /** Creates the canonical 1.0 HEADER for a Primary account. */
    public HeaderBody(String login, byte[] initialBlockchainKey32) {
        this(login, initialBlockchainKey32, DEFAULT_LICENSE, PRIMARY, List.of());
    }

    public static HeaderBody forCoreContent(String login, byte[] initialBlockchainKey32) {
        return new HeaderBody(login, initialBlockchainKey32);
    }

    public static HeaderBody identity(String login, byte[] initialBlockchainKey32, String license,
                                      int accountType, List<String> previousAccounts) {
        return new HeaderBody(login, initialBlockchainKey32, license, accountType, previousAccounts);
    }

    private HeaderBody(String login, byte[] initialBlockchainKey32, String license,
                       int accountType, List<String> previousAccounts) {
        this.subType = SUBTYPE_COMPAT;
        this.version = VER;
        this.tag = TAG;
        this.login = Objects.requireNonNull(login, "login == null");
        this.initialBlockchainKey32 = Arrays.copyOf(Objects.requireNonNull(initialBlockchainKey32, "initialBlockchainKey32 == null"), initialBlockchainKey32.length);
        this.license = Objects.requireNonNull(license, "license == null");
        this.accountType = accountType;
        this.previousAccounts = List.copyOf(Objects.requireNonNull(previousAccounts, "previousAccounts == null"));
        this.legacyCc0Encoding = false;
        check();
    }

    @Override
    public HeaderBody check() {
        if ((subType & 0xFFFF) != SUBTYPE_COMPAT || (version != VER && version != LEGACY_VER)) throw new IllegalArgumentException("Bad HeaderBody version");
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(license) || license.getBytes(StandardCharsets.UTF_8).length > (version == VER ? 65535 : 255))
            throw new IllegalArgumentException("HEADER license exceeds version byte limit");
        if (login.isBlank()) throw new IllegalArgumentException("Login is blank");
        byte[] loginUtf8 = login.getBytes(StandardCharsets.UTF_8);
        boolean legacyLogin = login.matches("^[A-Za-z0-9_]+$");
        boolean namespacedLogin = loginUtf8.length <= 30 && login.matches("^[A-Za-z0-9_]+@[a-z0-9_]+$");
        if (!legacyLogin && !namespacedLogin) throw new IllegalArgumentException("Login must be legacy [A-Za-z0-9_]+ or registered-case login@namespace (max 30 bytes)");
        if (loginUtf8.length > 255) throw new IllegalArgumentException("Login utf8 len must be 1..255");
        if (version == LEGACY_VER && (accountType != null || !previousAccounts.isEmpty())) throw new IllegalArgumentException("Legacy HEADER has no account type");
        if (version == VER && (accountType == null || accountType < ALTERNATIVE || accountType > AI)) throw new IllegalArgumentException("Bad HEADER account type");
        if (previousAccounts.size() > 10 || (!Integer.valueOf(PRIMARY).equals(accountType) && !previousAccounts.isEmpty()))
            throw new IllegalArgumentException("Bad HEADER previous account count");
        var seen = new java.util.HashSet<String>();
        seen.add(login.toLowerCase(Locale.ROOT));
        for (String prev : previousAccounts) {
            if (!(prev.matches("^[A-Za-z0-9_]{1,255}$") || (prev.length() <= 30 && prev.matches("^[A-Za-z0-9_]+@[a-z0-9_]+$")))
                    || !seen.add(prev.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Bad, duplicate or self HEADER previous account");
        }
        byte[] previous = String.join(",", previousAccounts).getBytes(StandardCharsets.UTF_8);
        if (previous.length > 0xFFFF) throw new IllegalArgumentException("HEADER previous accounts are too long");
        requireNonZeroKey(initialBlockchainKey32);
        return this;
    }

    @Override
    public byte[] toBytes() {
        check();
        byte[] loginUtf8 = login.getBytes(StandardCharsets.UTF_8);
        byte[] licenseUtf8 = license.getBytes(StandardCharsets.UTF_8);
        if (version == LEGACY_VER) {
            byte[] field = legacyCc0Encoding ? LEGACY_CC0 : ByteBuffer.allocate(1 + licenseUtf8.length).put((byte) licenseUtf8.length).put(licenseUtf8).array();
            return ByteBuffer.allocate(TAG_LEN + 1 + loginUtf8.length + field.length + 32)
                    .put(TAG_ASCII).put((byte) loginUtf8.length).put(loginUtf8).put(field).put(initialBlockchainKey32).array();
        }
        byte[] previous = String.join(",", previousAccounts).getBytes(StandardCharsets.UTF_8);
        int identitySize = 1 + (accountType == PRIMARY ? 2 + previous.length : 0);
        ByteBuffer bb = ByteBuffer.allocate(TAG_LEN + 1 + loginUtf8.length + identitySize + 2 + licenseUtf8.length + 32).order(ByteOrder.BIG_ENDIAN);
        bb.put(TAG_ASCII).put((byte) loginUtf8.length).put(loginUtf8).put(accountType.byteValue());
        if (accountType == PRIMARY) bb.putShort((short) previous.length).put(previous);
        bb.putShort((short) licenseUtf8.length);
        bb.put(licenseUtf8).put(initialBlockchainKey32);
        return bb.array();
    }

    private static void requireNonZeroKey(byte[] key) {
        if (key == null || key.length != 32) throw new IllegalArgumentException("initialBlockchainKey32 must be 32 bytes");
        boolean any = false;
        for (byte b : key) any |= b != 0;
        if (!any) throw new IllegalArgumentException("initialBlockchainKey32 must not be zero");
    }

    @Override
    public String toString() {
        return "HeaderBody{version=1.0, login='" + login + "', accountType=" + accountType + ", license=" + license + ", initialBlockchainKey32=<32 bytes>}";
    }
}
