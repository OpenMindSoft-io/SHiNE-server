package blockchain.body;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Shared codec/validation for canonical SHiNE target formats. */
final class BodyTargetSupport {
    private BodyTargetSupport() {}

    record ExternalTarget(String login, int forkNumber, int blockNumber, byte[] blockHash32) {}

    static ExternalTarget readExternal(ByteBuffer bb, String ctx, int bytesRequiredAfterTarget) {
        ensureMin(bb, 1 + 1 + 2 + 4 + 32 + bytesRequiredAfterTarget, ctx + " target too short");
        int loginLen = Byte.toUnsignedInt(bb.get());
        if (loginLen <= 0) throw new IllegalArgumentException(ctx + " toLoginLen is 0");
        ensureMin(bb, loginLen + 2 + 4 + 32 + bytesRequiredAfterTarget, ctx + " target payload too short");

        byte[] loginBytes = new byte[loginLen];
        bb.get(loginBytes);
        String login = decodeStrictUtf8(loginBytes, ctx + " toLogin");
        if (login.isBlank()) throw new IllegalArgumentException(ctx + " toLogin is blank");

        int forkNumber = Short.toUnsignedInt(bb.getShort());
        validateForkNumber(forkNumber, ctx);
        int blockNumber = bb.getInt();
        if (blockNumber < 0) throw new IllegalArgumentException(ctx + " toBlockGlobalNumber < 0");

        byte[] hash = new byte[32];
        bb.get(hash);
        requireNonZeroHash32(hash, ctx + " toBlockHash32");
        return new ExternalTarget(login, forkNumber, blockNumber, hash);
    }

    static int externalSize(String login) {
        return 1 + loginBytes(login).length + 2 + 4 + 32;
    }

    static void writeExternal(ByteBuffer bb, String login, int forkNumber, int blockNumber, byte[] hash32, String ctx) {
        byte[] loginBytes = loginBytes(login);
        validateForkNumber(forkNumber, ctx);
        if (blockNumber < 0) throw new IllegalArgumentException(ctx + " toBlockGlobalNumber < 0");
        requireNonZeroHash32(hash32, ctx + " toBlockHash32");

        bb.put((byte) loginBytes.length);
        bb.put(loginBytes);
        bb.putShort((short) forkNumber);
        bb.putInt(blockNumber);
        bb.put(hash32);
    }

    static void validateExternal(String login, Integer forkNumber, Integer blockNumber, byte[] hash32, String ctx) {
        loginBytes(login);
        if (forkNumber == null) throw new IllegalArgumentException(ctx + " toForkNumber is null");
        validateForkNumber(forkNumber, ctx);
        if (blockNumber == null || blockNumber < 0) throw new IllegalArgumentException(ctx + " toBlockGlobalNumber invalid");
        requireNonZeroHash32(hash32, ctx + " toBlockHash32");
    }

    static void validateCompact(Integer blockNumber, byte[] hash32, String ctx) {
        if (blockNumber == null || blockNumber < 0) throw new IllegalArgumentException(ctx + " toBlockGlobalNumber invalid");
        requireNonZeroHash32(hash32, ctx + " toBlockHash32");
    }

    static byte[] readCompactHash(ByteBuffer bb, String ctx) {
        ensureMin(bb, 4 + 32, ctx + " target too short");
        int blockNumber = bb.getInt();
        if (blockNumber < 0) throw new IllegalArgumentException(ctx + " toBlockGlobalNumber < 0");
        byte[] hash = new byte[32];
        bb.get(hash);
        requireNonZeroHash32(hash, ctx + " toBlockHash32");
        return hash;
    }

    static byte[] loginBytes(String login) {
        if (login == null || login.isBlank()) throw new IllegalArgumentException("toLogin is blank");
        byte[] bytes = login.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > 255) throw new IllegalArgumentException("toLogin utf8 len must be 1..255");
        return bytes;
    }

    static void validateForkNumber(int forkNumber, String ctx) {
        if (forkNumber < 1 || forkNumber > 999) {
            throw new IllegalArgumentException(ctx + " toForkNumber must be 1..999");
        }
    }

    static void requireNonZeroHash32(byte[] hash32, String field) {
        if (hash32 == null || hash32.length != 32) throw new IllegalArgumentException(field + " must be 32 bytes");
        boolean any = false;
        for (byte b : hash32) any |= b != 0;
        if (!any) throw new IllegalArgumentException(field + " must not be zero hash");
    }

    static byte[] copyHash(byte[] hash32) {
        return hash32 == null ? null : Arrays.copyOf(hash32, 32);
    }

    static String decodeStrictUtf8(byte[] bytes, String field) {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException(field + " is not valid UTF-8", e);
        }
    }

    static void ensureMin(ByteBuffer bb, int need, String msg) {
        if (bb.remaining() < need) throw new IllegalArgumentException(msg + " (need=" + need + ", remaining=" + bb.remaining() + ")");
    }
}
