package server.logic.ws_protocol.JSON.messages;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class SignedMessageBlock {
    static final byte[] PREFIX = "SHiNE_DM".getBytes(StandardCharsets.US_ASCII);

    static final int TYPE_INCOMING_TEXT = 1;
    static final int TYPE_OUTGOING_COPY = 2;
    static final int TYPE_READ_INCOMING = 3;
    static final int TYPE_READ_OUTGOING_COPY = 4;
    static final int TYPE_MESSAGE_DELETED_BY_SENDER = 5;
    static final int TYPE_MESSAGE_DELETED_BY_RECIPIENT = 6;
    static final int TYPE_CONVERSATION_DELETED_BY_SENDER = 7;
    static final int TYPE_CONVERSATION_DELETED_BY_RECIPIENT = 8;

    final String toLogin;
    final String fromLogin;
    final long timeMs;
    final long nonce;
    final int messageType;
    final long revisionTimeMs;
    final long reencryptedAtMs;
    final int formatVersionMajor;
    final int formatVersionMinor;
    final byte[] bodyBytes;
    final EncryptedBodyPayload encryptedBody;
    final ReadReceiptPayload readReceiptBody;
    final byte[] signedBody;
    final byte[] signature64;
    final byte[] rawPacket;

    private SignedMessageBlock(
            String toLogin,
            String fromLogin,
            long timeMs,
            long nonce,
            int messageType,
            long revisionTimeMs,
            long reencryptedAtMs,
            int formatVersionMajor,
            int formatVersionMinor,
            byte[] bodyBytes,
            EncryptedBodyPayload encryptedBody,
            ReadReceiptPayload readReceiptBody,
            byte[] signedBody,
            byte[] signature64,
            byte[] rawPacket
    ) {
        this.toLogin = toLogin;
        this.fromLogin = fromLogin;
        this.timeMs = timeMs;
        this.nonce = nonce;
        this.messageType = messageType;
        this.revisionTimeMs = revisionTimeMs;
        this.reencryptedAtMs = reencryptedAtMs;
        this.formatVersionMajor = formatVersionMajor;
        this.formatVersionMinor = formatVersionMinor;
        this.bodyBytes = bodyBytes;
        this.encryptedBody = encryptedBody;
        this.readReceiptBody = readReceiptBody;
        this.signedBody = signedBody;
        this.signature64 = signature64;
        this.rawPacket = rawPacket;
    }

    static SignedMessageBlock parse(byte[] raw, int maxBodyBytes) {
        if (raw == null || raw.length < PREFIX.length + 2 + 1 + 1 + 8 + 4 + 1 + 8 + 8 + 4 + 64) {
            throw new IllegalArgumentException("BAD_LEN");
        }
        if (!startsWith(raw, PREFIX)) {
            throw new IllegalArgumentException("BAD_PREFIX");
        }

        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN);
        bb.position(PREFIX.length);

        int major = Byte.toUnsignedInt(bb.get());
        int minor = Byte.toUnsignedInt(bb.get());
        if (major != 1 || minor != 0) {
            throw new IllegalArgumentException("BAD_FORMAT_VERSION");
        }

        String toLogin = readAscii(bb, 1, 60, "BAD_TO_LOGIN");
        String fromLogin = readAscii(bb, 1, 60, "BAD_FROM_LOGIN");
        long timeMs = bb.getLong();
        if (timeMs < 0) throw new IllegalArgumentException("BAD_TIME");
        long nonce = Integer.toUnsignedLong(bb.getInt());
        int messageType = Byte.toUnsignedInt(bb.get());
        ensureMessageType(messageType);
        long revisionTimeMs = bb.getLong();
        if (revisionTimeMs < 0) throw new IllegalArgumentException("BAD_REVISION_TIME");
        long reencryptedAtMs = bb.getLong();
        if (reencryptedAtMs < 0) throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");

        long bodyLen = Integer.toUnsignedLong(bb.getInt());
        if (bodyLen > maxBodyBytes) {
            throw new IllegalArgumentException("BAD_MESSAGE_LEN");
        }
        if (bb.remaining() != bodyLen + 64) {
            throw new IllegalArgumentException("BAD_LEN");
        }

        byte[] bodyBytes = new byte[(int) bodyLen];
        bb.get(bodyBytes);
        byte[] signature64 = new byte[64];
        bb.get(signature64);
        byte[] signedBody = Arrays.copyOf(raw, raw.length - 64);

        EncryptedBodyPayload encryptedBody = null;
        ReadReceiptPayload readReceiptBody = null;

        if (messageType == TYPE_INCOMING_TEXT || messageType == TYPE_OUTGOING_COPY) {
            if (bodyBytes.length == 0) throw new IllegalArgumentException("BAD_MESSAGE_LEN");
        } else if (messageType == TYPE_READ_INCOMING || messageType == TYPE_READ_OUTGOING_COPY) {
            if (bodyBytes.length == 0) throw new IllegalArgumentException("BAD_RECEIPT_PAYLOAD_LEN");
            if (revisionTimeMs != 0 || reencryptedAtMs != 0) {
                throw new IllegalArgumentException("BAD_RECEIPT_REVISION");
            }
            readReceiptBody = ReadReceiptPayload.parse(bodyBytes);
        } else if (messageType == TYPE_MESSAGE_DELETED_BY_SENDER || messageType == TYPE_MESSAGE_DELETED_BY_RECIPIENT) {
            if (bodyBytes.length != 0) throw new IllegalArgumentException("BAD_DELETE_BODY");
            if (revisionTimeMs <= 0) throw new IllegalArgumentException("BAD_REVISION_TIME");
            if (reencryptedAtMs != 0) throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");
        } else if (messageType == TYPE_CONVERSATION_DELETED_BY_SENDER || messageType == TYPE_CONVERSATION_DELETED_BY_RECIPIENT) {
            if (bodyBytes.length != 0) throw new IllegalArgumentException("BAD_DELETE_BODY");
            if (revisionTimeMs != 0) throw new IllegalArgumentException("BAD_REVISION_TIME");
            if (reencryptedAtMs != 0) throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");
        }

        return new SignedMessageBlock(
                toLogin,
                fromLogin,
                timeMs,
                nonce,
                messageType,
                revisionTimeMs,
                reencryptedAtMs,
                major,
                minor,
                bodyBytes,
                encryptedBody,
                readReceiptBody,
                signedBody,
                signature64,
                raw
        );
    }

    boolean isIncomingCopyType() {
        return messageType == TYPE_INCOMING_TEXT;
    }

    boolean isOutgoingCopyType() {
        return messageType == TYPE_OUTGOING_COPY;
    }

    boolean isContentType() {
        return messageType == TYPE_INCOMING_TEXT || messageType == TYPE_OUTGOING_COPY;
    }

    boolean isReadReceiptType() {
        return messageType == TYPE_READ_INCOMING || messageType == TYPE_READ_OUTGOING_COPY;
    }

    boolean isMessageDeleteType() {
        return messageType == TYPE_MESSAGE_DELETED_BY_SENDER || messageType == TYPE_MESSAGE_DELETED_BY_RECIPIENT;
    }

    boolean isConversationDeleteType() {
        return messageType == TYPE_CONVERSATION_DELETED_BY_SENDER || messageType == TYPE_CONVERSATION_DELETED_BY_RECIPIENT;
    }

    boolean isDeleteType() {
        return isMessageDeleteType() || isConversationDeleteType();
    }

    boolean isSignedByRecipient() {
        return (messageType == TYPE_INCOMING_TEXT && reencryptedAtMs > 0)
                || messageType == TYPE_MESSAGE_DELETED_BY_RECIPIENT
                || messageType == TYPE_CONVERSATION_DELETED_BY_RECIPIENT;
    }

    private static void ensureMessageType(int messageType) {
        if (messageType < TYPE_INCOMING_TEXT || messageType > TYPE_CONVERSATION_DELETED_BY_RECIPIENT) {
            throw new IllegalArgumentException("BAD_MESSAGE_TYPE");
        }
    }

    private static boolean startsWith(byte[] raw, byte[] prefix) {
        if (raw.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (raw[i] != prefix[i]) return false;
        }
        return true;
    }

    private static String readAscii(ByteBuffer bb, int minLen, int maxLen, String code) {
        if (!bb.hasRemaining()) throw new IllegalArgumentException(code);
        int len = Byte.toUnsignedInt(bb.get());
        if (len < minLen || len > maxLen || bb.remaining() < len) {
            throw new IllegalArgumentException(code);
        }
        byte[] bytes = new byte[len];
        bb.get(bytes);
        for (byte b : bytes) {
            if (b < 0x20 || b > 0x7E) throw new IllegalArgumentException(code);
        }
        return new String(bytes, StandardCharsets.US_ASCII);
    }
}
