package server.logic.ws_protocol.JSON.handlers.keyRotation;

import blockchain.BchBlockEntry;
import blockchain.BchCryptoVerifier;
import blockchain.MsgSubType;
import blockchain.body.ForkBody;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainLocks;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationAddBlock_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.sync.ArweavePublishSignal;
import shine.db.DbController;
import shine.db.dao.BlocksDAO;
import shine.db.dao.KeyRotationCandidateBlocksDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.entities.BlockEntry;
import shine.db.entities.KeyRotationCandidateBlockEntry;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

import java.sql.Connection;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Принимает DataItem будущего fork во время COPYING_CHAIN.
 * Candidate-блок сохраняется отдельно от blocks и не влияет на materialized state.
 */
public final class Net_KeyRotationAddBlock_Handler implements JsonMessageHandler {
    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();
    private final KeyRotationCandidateBlocksDAO candidates = KeyRotationCandidateBlocksDAO.getInstance();
    private final BlocksDAO blocks = BlocksDAO.getInstance();
    private final shine.db.dao.CanonicalChainResolver canonicalChain = shine.db.dao.CanonicalChainResolver.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationAddBlock_Request req = (Net_KeyRotationAddBlock_Request) baseReq;
        if (utils.config.ServerEnvironment.TEST_MODE)
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DISABLED", "Смена ключей в test5511 отключена");
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        if (req.getBlockNumber() < 0 || req.getBlockBytesB64() == null || req.getBlockBytesB64().isBlank()) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_BLOCK", "blockNumber и blockBytesB64 обязательны");
        }

        try {
            blockchain.CoreContentTransport.requireApp(blockchain.CoreContentContainer.unpack(Base64Ws.decode(req.getBlockBytesB64())).core());
        } catch (blockchain.CoreContentTransport.WrongAppNamespace e) {
            return NetExceptionResponseFactory.error(req, 422, "WRONG_APP_NAMESPACE", "Блок принадлежит другой сети SHiNE");
        } catch (IllegalArgumentException e) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_BLOCK", "Некорректный формат блока");
        }
        String login = ctx.getLogin().trim();
        KeyRotationSessionEntry initial;
        try {
            initial = rotations.getActiveByLogin(login);
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_DB_ERROR", "Не удалось прочитать состояние смены ключей");
        }
        if (initial == null || initial.getStatus() != KeyRotationStatus.COPYING_CHAIN) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_COPYING", "Ротация не находится на этапе COPYING_CHAIN");
        }

        ReentrantLock lock = BlockchainLocks.lockFor(initial.getCandidateBlockchainName());
        lock.lock();
        try (Connection c = DbController.getInstance().getConnection()) {
            KeyRotationSessionEntry session = rotations.getActiveByLogin(c, login);
            if (session == null || session.getStatus() != KeyRotationStatus.COPYING_CHAIN) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_COPYING", "Ротация больше не находится на этапе COPYING_CHAIN");
            }

            int stored = candidates.countStored(c, session.getId());
            int expectedBlockNumber = session.getForkFromBlock() + 1;
            KeyRotationCandidateBlockEntry existing = candidates.getByNumber(c, session.getId(), req.getBlockNumber());
            if (existing != null) {
                BchBlockEntry repeated;
                try { repeated = BchBlockEntry.fromCoreContent(Base64Ws.decode(req.getBlockBytesB64())); }
                catch (Exception e) { return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_BLOCK", "Не удалось распарсить DataItem"); }
                if (!Arrays.equals(existing.getBlockHash(), repeated.getHash32()) || !Arrays.equals(existing.getDataItemId(), repeated.getDataItemId32()) || !Arrays.equals(existing.getBlockBytes(), repeated.toBytes())) {
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_BLOCK_CONFLICT", "TECH_FORK уже сохранён с другим содержимым");
                }
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), session);
            }
            if (req.getBlockNumber() != expectedBlockNumber) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_BLOCK_OUT_OF_ORDER", "Segmented fork принимает только TECH_FORK #" + expectedBlockNumber);
            }
            if (stored >= 1) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_CHAIN_ALREADY_COMPLETE", "TECH_FORK уже принят сервером");
            }

            final byte[] raw;
            final BchBlockEntry block;
            try {
                raw = Base64Ws.decode(req.getBlockBytesB64());
                block = BchBlockEntry.fromCoreContent(raw);
                block.body.check();
            } catch (Exception e) {
                return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_BLOCK", "Некорректный SHiNE/ANS-104 блок");
            }
            if (block.blockNumber != req.getBlockNumber()) {
                return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BLOCK_NUMBER_MISMATCH", "blockNumber запроса не совпадает с блоком");
            }
            if (!requestPrevHashMatches(req.getPrevBlockHash(), block.prevHash32)) {
                return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_PREV_HASH_MISMATCH", "prevBlockHash запроса не совпадает с блоком");
            }
            byte[] newBlockchainKey;
            try {
                newBlockchainKey = Base64.getDecoder().decode(session.getNewBlockchainKey());
            } catch (Exception e) {
                return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_BAD_STORED_KEY", "Некорректный new blockchain public key в rotation session");
            }
            if (newBlockchainKey.length != 32 || !BchCryptoVerifier.verifyBlock(block, newBlockchainKey)) {
                return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_SIGNATURE", "Candidate DataItem должен быть подписан новым blockchain key");
            }

            String validationError;
            try {
                validationError = validateCandidate(c, session, block);
            } catch (Exception e) {
                return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_VALIDATE_FAILED", "Не удалось проверить candidate-блок");
            }
            if (validationError != null) {
                return NetExceptionResponseFactory.error(req, 400, validationError, "Candidate-блок не соответствует выбранному fork");
            }

            KeyRotationCandidateBlockEntry entry = new KeyRotationCandidateBlockEntry();
            entry.setRotationSessionId(session.getId());
            entry.setLogin(login);
            entry.setCandidateBlockchainName(session.getCandidateBlockchainName());
            entry.setBlockNumber(block.blockNumber);
            entry.setBlockHash(block.getHash32());
            entry.setDataItemId(block.getDataItemId32());
            entry.setBlockBytes(raw);
            entry.setCreatedAtMs(System.currentTimeMillis());

            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                candidates.insertOrGet(c, entry);
                c.commit();
            } catch (Exception e) {
                c.rollback();
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_BLOCK_CONFLICT", "Не удалось сохранить candidate-блок");
            } finally {
                c.setAutoCommit(oldAutoCommit);
            }

            // Как и обычный пользовательский блок, candidate сразу ставится в неблокирующую Turbo-очередь.
            // При сетевой ошибке pending-флаг остаётся TRUE и его подберёт плановый retry.
            ArweavePublishSignal.keyRotationCandidateAccepted(entry.getDataItemId());

            // progressCurrent обновляет Arweave publisher только после реальной публикации.
            KeyRotationSessionEntry refreshed = rotations.getActiveByLogin(login);
            return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), refreshed == null ? session : refreshed);
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_ADD_BLOCK_FAILED", "Не удалось принять candidate-блок");
        } finally {
            lock.unlock();
        }
    }

    private String validateCandidate(Connection c, KeyRotationSessionEntry session, BchBlockEntry candidate) throws Exception {
        int techForkNumber = session.getForkFromBlock() + 1;
        if (candidate.blockNumber != techForkNumber) return "KEY_ROTATION_UNEXPECTED_BLOCK_NUMBER";
        if ((candidate.type & 0xFFFF) != 0
                || (candidate.subType & 0xFFFF) != (MsgSubType.TECH_FORK & 0xFFFF)
                || !(candidate.body instanceof ForkBody fork)) {
            return "KEY_ROTATION_TECH_FORK_REQUIRED";
        }
        if (!Arrays.equals(candidate.prevHash32, session.getForkFromHash())) return "KEY_ROTATION_TECH_FORK_PREV_HASH";

        BlockEntry techTail = canonicalChain.getLastLineBlock(c, session.getSourceBlockchainName(), 0, 0, candidate.blockNumber);
        if (techTail == null) techTail = canonicalChain.getBlock(c, session.getSourceBlockchainName(), 0);
        if (techTail == null || fork.prevLineNumber != techTail.getBlockNumber()
                || !Arrays.equals(fork.prevLineHash32, techTail.getBlockHash())) return "KEY_ROTATION_TECH_FORK_LINE";
        BlockEntry forkSourceEntry = canonicalChain.getBlock(c, session.getSourceBlockchainName(), session.getForkFromBlock());
        BlockEntry tipSourceEntry = blocks.getByNumber(c, session.getSourceBlockchainName(), session.getSourceTipBlock());
        if (forkSourceEntry == null || tipSourceEntry == null) return "KEY_ROTATION_SOURCE_BLOCK_MISSING";
        BchBlockEntry forkSource = BchBlockEntry.fromCoreContent(forkSourceEntry.getBlockBytes());
        BchBlockEntry tipSource = BchBlockEntry.fromCoreContent(tipSourceEntry.getBlockBytes());

        byte[] oldBlockchain = Base64.getDecoder().decode(session.getOldBlockchainKey());
        if (!Arrays.equals(fork.parentBlockchainKey32, oldBlockchain)) return "KEY_ROTATION_TECH_FORK_PARENT_KEY";
        if (fork.forkPointBlockNumber != session.getForkFromBlock()) return "KEY_ROTATION_TECH_FORK_POINT";
        if (!Arrays.equals(fork.forkPointBlockHash32, session.getForkFromHash())) return "KEY_ROTATION_TECH_FORK_POINT_HASH";
        if (fork.forkPointTimestampMs != Math.multiplyExact(forkSource.timestamp, 1000L)) return "KEY_ROTATION_TECH_FORK_POINT_TIME";
        if (fork.parentTipBlockNumber != session.getSourceTipBlock()) return "KEY_ROTATION_TECH_FORK_TIP";
        if (!Arrays.equals(fork.parentTipBlockHash32, session.getSourceTipHash())) return "KEY_ROTATION_TECH_FORK_TIP_HASH";
        if (fork.parentTipTimestampMs != Math.multiplyExact(tipSource.timestamp, 1000L)) return "KEY_ROTATION_TECH_FORK_TIP_TIME";
        if (fork.discardedBlocksCount != session.getSourceTipBlock() - session.getForkFromBlock()) return "KEY_ROTATION_TECH_FORK_DISCARDED";
        if (fork.reasonCode != session.getReasonCode()) return "KEY_ROTATION_TECH_FORK_REASON";
        if (!normalizeComment(fork.comment).equals(normalizeComment(session.getComment()))) return "KEY_ROTATION_TECH_FORK_COMMENT";
        return null;
    }

    private static boolean requestPrevHashMatches(String raw, byte[] actual) {
        if (raw == null || raw.isBlank()) {
            return isZero32(actual);
        }
        try {
            return Arrays.equals(KeyRotationApiSupport.parseHash32(raw), actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isZero32(byte[] value) {
        if (value == null || value.length != 32) return false;
        for (byte b : value) if (b != 0) return false;
        return true;
    }

    private static String normalizeComment(String value) {
        if (value == null) return "";
        return value.trim().replace("\r\n", "\n").replace('\r', '\n');
    }
}
