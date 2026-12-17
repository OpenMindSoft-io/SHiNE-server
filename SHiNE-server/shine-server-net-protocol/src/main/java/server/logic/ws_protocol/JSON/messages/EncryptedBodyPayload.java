package server.logic.ws_protocol.JSON.messages;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class EncryptedBodyPayload {
    static final int CRYPTO_METHOD_X25519_HKDF_AES_GCM = 1;

    final int cryptoMethod;
    final int cryptoVersion;
    final byte[] ephemeralPubKey;
    final byte[] iv;
    final byte[] cipherText;

    private EncryptedBodyPayload(
            int cryptoMethod,
            int cryptoVersion,
            byte[] ephemeralPubKey,
            byte[] iv,
            byte[] cipherText
    ) {
        this.cryptoMethod = cryptoMethod;
        this.cryptoVersion = cryptoVersion;
        this.ephemeralPubKey = ephemeralPubKey;
        this.iv = iv;
        this.cipherText = cipherText;
    }

    static EncryptedBodyPayload parse(byte[] body, int maxBodyBytes) {
        if (body == null || body.length < 1 + 1 + 1 + 1 + 4) {
            throw new IllegalArgumentException("BAD_ENCRYPTED_BODY");
        }
        ByteBuffer bb = ByteBuffer.wrap(body).order(ByteOrder.BIG_ENDIAN);

        int cryptoMethod = Byte.toUnsignedInt(bb.get());
        int cryptoVersion = Byte.toUnsignedInt(bb.get());
        if (cryptoMethod != CRYPTO_METHOD_X25519_HKDF_AES_GCM || cryptoVersion != 0) {
            throw new IllegalArgumentException("BAD_CRYPTO_METHOD");
        }

        int ephemeralPubKeyLen = Byte.toUnsignedInt(bb.get());
        if (ephemeralPubKeyLen <= 0 || bb.remaining() < ephemeralPubKeyLen) {
            throw new IllegalArgumentException("BAD_ENCRYPTED_BODY");
        }
        byte[] ephemeralPubKey = new byte[ephemeralPubKeyLen];
        bb.get(ephemeralPubKey);

        int ivLen = Byte.toUnsignedInt(bb.get());
        if (ivLen <= 0 || bb.remaining() < ivLen + 4) {
            throw new IllegalArgumentException("BAD_ENCRYPTED_BODY");
        }
        byte[] iv = new byte[ivLen];
        bb.get(iv);

        long cipherTextLen = Integer.toUnsignedLong(bb.getInt());
        if (cipherTextLen <= 0 || cipherTextLen > maxBodyBytes || bb.remaining() != cipherTextLen) {
            throw new IllegalArgumentException("BAD_ENCRYPTED_BODY");
        }
        byte[] cipherText = new byte[(int) cipherTextLen];
        bb.get(cipherText);

        return new EncryptedBodyPayload(
                cryptoMethod,
                cryptoVersion,
                ephemeralPubKey,
                iv,
                cipherText
        );
    }
}
