package server.logic.ws_protocol.JSON.messages;

import shine.db.dao.CurrentUsersDAO;
import shine.db.entities.SignedMessageEntry;
import shine.db.entities.CurrentUserEntry;
import utils.crypto.Ed25519Util;

import java.util.Base64;

final class SignedMessagesCore {
    private static final int MAX_BODY_BYTES = 16384;

    private SignedMessagesCore() {}

    static SignedMessageBlock parseFromB64(String blobB64) {
        try {
            byte[] raw = Base64.getDecoder().decode(blobB64.trim());
            return SignedMessageBlock.parse(raw, MAX_BODY_BYTES);
        } catch (IllegalArgumentException e) {
            String code = e.getMessage();
            if (code == null || code.isBlank()) {
                throw new IllegalArgumentException("BAD_BLOCK_FORMAT");
            }
            switch (code) {
                case "BAD_PREFIX",
                        "BAD_LEN",
                        "BAD_TO_LOGIN",
                        "BAD_FROM_LOGIN",
                        "BAD_TIME",
                        "BAD_MESSAGE_TYPE",
                        "BAD_MESSAGE_LEN",
                        "BAD_FORMAT_VERSION",
                        "BAD_REVISION_TIME",
                        "BAD_REENCRYPTED_TIME",
                        "BAD_DELETE_BODY",
                        "BAD_RECEIPT_PAYLOAD_LEN",
                        "BAD_RECEIPT_TO_LOGIN",
                        "BAD_RECEIPT_FROM_LOGIN",
                        "BAD_RECEIPT_TIME",
                        "BAD_RECEIPT_REVISION",
                        "BAD_ENCRYPTED_BODY",
                        "BAD_CRYPTO_METHOD" -> throw e;
                default -> throw new IllegalArgumentException("BAD_BLOCK_FORMAT");
            }
        }
    }

    static void verifyUsersAndSignature(SignedMessageBlock block) throws Exception {
        CurrentUserEntry from = resolveUser(block.fromLogin);
        CurrentUserEntry to = resolveUser(block.toLogin);
        if (from == null || to == null) {
            throw new IllegalArgumentException("USER_NOT_FOUND");
        }

        String signerLogin = block.isSignedByRecipient() ? block.toLogin : block.fromLogin;
        CurrentUserEntry signer = signerLogin.equalsIgnoreCase(block.fromLogin) ? from : to;
        byte[] pubKey32 = Ed25519Util.keyFromBase64(signer.getClientKey());
        if (!Ed25519Util.verify(block.signedBody, block.signature64, pubKey32)) {
            throw new IllegalArgumentException("BAD_SIGNATURE");
        }
    }

    private static CurrentUserEntry resolveUser(String login) throws Exception {
        return CurrentUsersDAO.getInstance().getByLogin(login);
    }

    static void validatePair(SignedMessageBlock incoming, SignedMessageBlock outgoing) {
        if (incoming.messageType % 2 == 0) throw new IllegalArgumentException("BAD_PAIR_TYPES");
        if (outgoing.messageType != incoming.messageType + 1) throw new IllegalArgumentException("BAD_PAIR_TYPES");
        if (!incoming.toLogin.equalsIgnoreCase(outgoing.toLogin)) throw new IllegalArgumentException("BAD_PAIR_KEYS");
        if (!incoming.fromLogin.equalsIgnoreCase(outgoing.fromLogin)) throw new IllegalArgumentException("BAD_PAIR_KEYS");
        if (incoming.timeMs != outgoing.timeMs) throw new IllegalArgumentException("BAD_PAIR_KEYS");
        if (incoming.nonce != outgoing.nonce) throw new IllegalArgumentException("BAD_PAIR_KEYS");
        if (incoming.revisionTimeMs != outgoing.revisionTimeMs) throw new IllegalArgumentException("BAD_REVISION_TIME");
        if (incoming.reencryptedAtMs != outgoing.reencryptedAtMs) throw new IllegalArgumentException("BAD_REENCRYPTED_TIME");
        if (incoming.formatVersionMajor != outgoing.formatVersionMajor
                || incoming.formatVersionMinor != outgoing.formatVersionMinor) {
            throw new IllegalArgumentException("BAD_FORMAT_VERSION");
        }

        if (incoming.isReadReceiptType()) {
            if (!outgoing.isReadReceiptType()) throw new IllegalArgumentException("BAD_PAIR_TYPES");
            ReadReceiptPayload inRef = incoming.readReceiptBody;
            ReadReceiptPayload outRef = outgoing.readReceiptBody;
            if (!inRef.refToLogin.equalsIgnoreCase(outRef.refToLogin)
                    || !inRef.refFromLogin.equalsIgnoreCase(outRef.refFromLogin)
                    || inRef.refTimeMs != outRef.refTimeMs
                    || inRef.refNonce != outRef.refNonce) {
                throw new IllegalArgumentException("BAD_RECEIPT_REF");
            }
            return;
        }

        if (!incoming.isContentType() || !outgoing.isContentType()) {
            throw new IllegalArgumentException("BAD_PAIR_TYPES");
        }
    }

    static SignedMessageEntry toEntry(SignedMessageBlock block, String sourceApi, String originSessionId) {
        String baseKey = SignedMessageKeys.baseKey(block.toLogin, block.fromLogin, block.timeMs, block.nonce);
        String messageKey = SignedMessageKeys.messageKey(block.toLogin, block.fromLogin, block.timeMs, block.nonce, block.messageType);

        SignedMessageEntry entry = new SignedMessageEntry();
        entry.setMessageKey(messageKey);
        entry.setBaseKey(baseKey);
        entry.setTargetLogin(primaryTargetLogin(block));
        entry.setFromLogin(block.fromLogin);
        entry.setToLogin(block.toLogin);
        entry.setTimeMs(block.timeMs);
        entry.setNonce(block.nonce);
        entry.setMessageType(block.messageType);
        entry.setRevisionTimeMs(block.revisionTimeMs);
        entry.setReencryptedAtMs(block.reencryptedAtMs);
        entry.setRawBlock(block.rawPacket);
        entry.setCreatedAtMs(System.currentTimeMillis());
        entry.setSourceApi(sourceApi);
        entry.setOriginSessionId(originSessionId);

        if (block.isReadReceiptType()) {
            ReadReceiptPayload ref = block.readReceiptBody;
            entry.setReceiptRefBaseKey(ref.refBaseKey());
        }

        return entry;
    }

    static String previewTextForPush(SignedMessageBlock block) {
        return "";
    }

    private static String primaryTargetLogin(SignedMessageBlock block) {
        if (block.messageType == SignedMessageBlock.TYPE_INCOMING_TEXT
                || block.messageType == SignedMessageBlock.TYPE_READ_INCOMING) {
            return block.toLogin;
        }
        if (block.messageType == SignedMessageBlock.TYPE_OUTGOING_COPY
                || block.messageType == SignedMessageBlock.TYPE_READ_OUTGOING_COPY) {
            return block.fromLogin;
        }
        return block.toLogin;
    }
}
