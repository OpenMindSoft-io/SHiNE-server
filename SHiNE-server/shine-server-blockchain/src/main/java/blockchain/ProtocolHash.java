package blockchain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

public final class ProtocolHash {
    private ProtocolHash() {}
    public static byte[] copy32(byte[] bytes) {
        if (bytes == null || bytes.length != 32) throw new IllegalArgumentException("Ожидается 32 байта");
        return bytes.clone();
    }
    public static byte[] sha256(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static String hex32(byte[] bytes) { return HexFormat.of().formatHex(copy32(bytes)); }
    public static byte[] fromHex32(String value) { return copy32(HexFormat.of().parseHex(value)); }
    public static String base64url32(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(copy32(bytes)); }
    public static byte[] fromBase64url32(String value) {
        byte[] result = copy32(Base64.getUrlDecoder().decode(value));
        if (!base64url32(result).equals(value)) throw new IllegalArgumentException("Неканонический base64url");
        return result;
    }
}
