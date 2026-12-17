package server.logic.ws_protocol.JSON.handlers.keyRotation;

import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationState_Response;
import shine.db.KeyEncodingUtil;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

import java.util.Arrays;
import java.util.Base64;

final class KeyRotationApiSupport {
    private KeyRotationApiSupport() {}

    /** Free identity не имеет Solana PDA и не вправе менять ключи/форки. */
    static server.logic.ws_protocol.JSON.entyties.Net_Response denyFreeRotation(
            server.logic.ws_protocol.JSON.entyties.Net_Request req, String login) {
        try {
            var identity = shine.db.dao.RegistrationIdentityDAO.getInstance().get(login);
            if (identity == null) return server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory.error(
                    req, 404, "KEY_ROTATION_USER_NOT_FOUND", "Пользователь не найден");
            if (identity.isFree()) return server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory.error(
                    req, 403, "KEY_ROTATION_PAID_ONLY", "Для смены ключей необходима регистрация в Solana");
            return null;
        } catch (java.sql.SQLException e) {
            // fail closed при неготовой миграции / ошибке БД
            return server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory.error(
                    req, 503, "KEY_ROTATION_IDENTITY_UNAVAILABLE", "Невозможно проверить полномочия пользователя");
        }
    }

    static String normalizePublicKey32(String raw) {
        String normalized = KeyEncodingUtil.normalizeKeyToBase64_32(raw);
        if (normalized == null || normalized.isBlank()) {
            throw new IllegalArgumentException("public key is empty");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(normalized);
            if (decoded.length != 32) throw new IllegalArgumentException("public key must be 32 bytes");
            return Base64.getEncoder().encodeToString(decoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("public key must be Base58/Base64 of 32 bytes", e);
        }
    }

    static byte[] parseHash32(String hex) {
        if (hex == null) throw new IllegalArgumentException("hash is null");
        String s = hex.trim();
        if (s.length() != 64) throw new IllegalArgumentException("hash must contain 64 hex chars");
        byte[] out = new byte[32];
        for (int i = 0; i < 32; i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("hash contains non-hex chars");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    static String toHex(byte[] bytes) {
        if (bytes == null) return null;
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    static String nextBlockchainName(String login, String source) {
        if (login == null || login.isBlank() || source == null || source.length() < 5) {
            throw new IllegalArgumentException("bad source blockchain name");
        }
        String prefix = login + "-";
        if (!source.startsWith(prefix) || source.length() != prefix.length() + 3) {
            throw new IllegalArgumentException("source blockchain name does not match login");
        }
        String suffix = source.substring(prefix.length());
        if (!suffix.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException("bad blockchain suffix");
        }
        int n = Integer.parseInt(suffix);
        if (n < 1 || n >= 999) throw new IllegalArgumentException("blockchain fork limit reached");
        return login + "-" + String.format("%03d", n + 1);
    }

    static void requireKeysChangedAndDistinct(String oldRoot, String oldBlockchain, String oldClient,
                                              String newRoot, String newBlockchain, String newClient) {
        java.util.Set<String> oldKeys = java.util.Set.of(oldRoot, oldBlockchain, oldClient);
        java.util.Set<String> newKeys = java.util.Set.of(newRoot, newBlockchain, newClient);
        if (newKeys.size() != 3) {
            throw new IllegalArgumentException("new root/blockchain/client keys must be distinct");
        }
        for (String newKey : newKeys) {
            if (oldKeys.contains(newKey)) {
                throw new IllegalArgumentException("new keys must not reuse any key from the old key set");
            }
        }
    }

    static boolean hashesEqual(byte[] a, byte[] b) {
        return Arrays.equals(a, b);
    }

    static Net_KeyRotationState_Response response(String op, String requestId, KeyRotationSessionEntry e) {
        Net_KeyRotationState_Response r = new Net_KeyRotationState_Response();
        r.setOp(op);
        r.setRequestId(requestId);
        r.setStatus(200);
        if (e == null) {
            r.setRotationStatus(KeyRotationStatus.NONE.name());
            return r;
        }
        r.setRotationSessionId(e.getId());
        r.setRotationStatus(e.getStatus().name());
        r.setSourceBlockchainName(e.getSourceBlockchainName());
        r.setCandidateBlockchainName(e.getCandidateBlockchainName());
        r.setOldRootKey(e.getOldRootKey());
        r.setOldBlockchainKey(e.getOldBlockchainKey());
        r.setOldClientKey(e.getOldClientKey());
        r.setNewRootKey(e.getNewRootKey());
        r.setNewBlockchainKey(e.getNewBlockchainKey());
        r.setNewClientKey(e.getNewClientKey());
        r.setForkFromBlock(e.getForkFromBlock());
        r.setForkFromHash(toHex(e.getForkFromHash()));
        r.setSourceTipBlock(e.getSourceTipBlock());
        r.setSourceTipHash(toHex(e.getSourceTipHash()));
        r.setReasonCode(e.getReasonCode());
        r.setComment(e.getComment());
        r.setProgressCurrent(e.getProgressCurrent());
        r.setProgressTotal(e.getProgressTotal());
        r.setPdaRotationSignature(e.getPdaRotationSignature());
        r.setWalletMigrationStatus(e.getWalletMigrationStatus());
        r.setMessageMigrationStatus(e.getMessageMigrationStatus());
        r.setLastError(e.getLastError());
        r.setRetryCount(e.getRetryCount());
        r.setCreatedAtMs(e.getCreatedAtMs());
        r.setUpdatedAtMs(e.getUpdatedAtMs());
        return r;
    }
}
