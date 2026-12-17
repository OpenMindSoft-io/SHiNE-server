package server.logic.ws_protocol.JSON.handlers.keyRotation;

import blockchain.BchBlockEntry;
import blockchain.BchCryptoVerifier;
import blockchain.MsgSubType;
import blockchain.body.ForkBody;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainLocks;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationFinishChain_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.DbController;
import shine.db.dao.BlocksDAO;
import shine.db.dao.KeyRotationCandidateBlocksDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.entities.BlockEntry;
import shine.db.entities.KeyRotationCandidateBlockEntry;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Проверяет, что candidate-chain полностью сохранена и опубликована в Arweave/Turbo,
 * затем переводит ротацию COPYING_CHAIN -> CHAIN_READY.
 */
public final class Net_KeyRotationFinishChain_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_KeyRotationFinishChain_Handler.class);

    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();
    private final KeyRotationCandidateBlocksDAO candidates = KeyRotationCandidateBlocksDAO.getInstance();
    private final BlocksDAO blocks = BlocksDAO.getInstance();
    private final shine.db.dao.CanonicalChainResolver canonicalChain = shine.db.dao.CanonicalChainResolver.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationFinishChain_Request req = (Net_KeyRotationFinishChain_Request) baseReq;
        if (utils.config.ServerEnvironment.TEST_MODE)
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DISABLED", "Смена ключей в test5511 отключена");
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        String login = ctx.getLogin().trim();

        KeyRotationSessionEntry initial;
        try {
            initial = rotations.getActiveByLogin(login);
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_DB_ERROR", "Не удалось прочитать состояние смены ключей");
        }
        if (initial == null) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_ACTIVE", "Активная ротация отсутствует");
        }
        if (initial.getStatus() == KeyRotationStatus.CHAIN_READY) {
            return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), initial);
        }
        if (initial.getStatus() != KeyRotationStatus.COPYING_CHAIN) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_COPYING", "Ротация не находится на этапе COPYING_CHAIN");
        }

        ReentrantLock lock = BlockchainLocks.lockFor(initial.getCandidateBlockchainName());
        lock.lock();
        try (Connection c = DbController.getInstance().getConnection()) {
            KeyRotationSessionEntry session = rotations.getActiveByLogin(c, login);
            if (session == null) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_ACTIVE", "Активная ротация отсутствует");
            }
            if (session.getStatus() == KeyRotationStatus.CHAIN_READY) {
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), session);
            }
            if (session.getStatus() != KeyRotationStatus.COPYING_CHAIN) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_NOT_COPYING", "Ротация больше не находится на этапе COPYING_CHAIN");
            }

            int expected = session.getProgressTotal();
            int stored = candidates.countStored(c, session.getId());
            int published = candidates.countPublished(c, session.getId());
            if (stored != expected) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_CHAIN_INCOMPLETE",
                        "Candidate-chain ещё не полностью загружена: " + stored + "/" + expected);
            }
            if (published != expected) {
                return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_CHAIN_NOT_PUBLISHED",
                        "Candidate-chain ещё не полностью опубликована в Arweave/Turbo: " + published + "/" + expected);
            }

            List<KeyRotationCandidateBlockEntry> entries = candidates.listBySession(c, session.getId());
            String validationError = validateCompleteChain(c, session, entries);
            if (validationError != null) {
                try { rotations.recordError(session.getId(), validationError); } catch (Exception ignored) { }
                return NetExceptionResponseFactory.error(req, 409, validationError, "Финальная проверка candidate-chain не пройдена");
            }
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_FINISH_CHAIN_FAILED", "Не удалось завершить проверку candidate-chain");
        } finally {
            lock.unlock();
        }

        try {
            KeyRotationSessionEntry ready = rotations.transition(
                    initial.getId(), KeyRotationStatus.COPYING_CHAIN, KeyRotationStatus.CHAIN_READY);
            rotations.clearError(initial.getId());
            return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), ready);
        } catch (Exception transitionFailure) {
            log.warn("KeyRotationFinishChain transition failed: login={}, sessionId={}",
                    login, initial.getId(), transitionFailure);
            // Идемпотентность для параллельного FinishChain из другой сессии.
            try {
                KeyRotationSessionEntry now = rotations.getActiveByLogin(login);
                if (now != null && now.getStatus() == KeyRotationStatus.CHAIN_READY) {
                    return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), now);
                }
            } catch (Exception ignored) { }
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_FINISH_CHAIN_RACE", "Состояние ротации изменилось во время FinishChain");
        }
    }

    private String validateCompleteChain(Connection c,
                                         KeyRotationSessionEntry session,
                                         List<KeyRotationCandidateBlockEntry> entries) throws Exception {
        if (session.getProgressTotal() != 1 || entries == null || entries.size() != 1) return "KEY_ROTATION_CHAIN_INCOMPLETE";
        KeyRotationCandidateBlockEntry stored=entries.get(0);
        int expectedNumber=session.getForkFromBlock()+1;
        if(stored.getBlockNumber()!=expectedNumber) return "KEY_ROTATION_CANDIDATE_GAP";
        if(stored.isArweavePublishPending() || stored.getArweavePublishedAtMs()==null) return "KEY_ROTATION_CHAIN_NOT_PUBLISHED";
        BchBlockEntry candidate;
        try { candidate=BchBlockEntry.fromCoreContent(stored.getBlockBytes()); candidate.body.check(); } catch(Exception e){ return "KEY_ROTATION_BAD_STORED_BLOCK"; }
        if(candidate.blockNumber!=expectedNumber) return "KEY_ROTATION_BLOCK_NUMBER_MISMATCH";
        if(!Arrays.equals(candidate.getHash32(),stored.getBlockHash())) return "KEY_ROTATION_STORED_HASH_MISMATCH";
        if(!Arrays.equals(candidate.getDataItemId32(),stored.getDataItemId())) return "KEY_ROTATION_STORED_DATAITEM_MISMATCH";
        byte[] newKey=Base64.getDecoder().decode(session.getNewBlockchainKey());
        if(newKey.length!=32 || !BchCryptoVerifier.verifyBlock(candidate,newKey)) return "KEY_ROTATION_BAD_SIGNATURE";
        if(!Arrays.equals(candidate.prevHash32,session.getForkFromHash())) return "KEY_ROTATION_CHAIN_HASH_MISMATCH";
        return validateAgainstRotation(c,session,candidate);
    }

    private String validateAgainstRotation(Connection c, KeyRotationSessionEntry session, BchBlockEntry candidate) throws Exception {
        if(candidate.blockNumber!=session.getForkFromBlock()+1) return "KEY_ROTATION_UNEXPECTED_BLOCK_NUMBER";
        if((candidate.type&0xFFFF)!=0 || (candidate.subType&0xFFFF)!=(MsgSubType.TECH_FORK&0xFFFF) || !(candidate.body instanceof ForkBody fork)) return "KEY_ROTATION_TECH_FORK_REQUIRED";
        if(!Arrays.equals(candidate.prevHash32,session.getForkFromHash())) return "KEY_ROTATION_TECH_FORK_PREV_HASH";
        BlockEntry techTail = canonicalChain.getLastLineBlock(c, session.getSourceBlockchainName(), 0, 0, candidate.blockNumber);
        if (techTail == null) techTail = canonicalChain.getBlock(c, session.getSourceBlockchainName(), 0);
        if (techTail == null || fork.prevLineNumber != techTail.getBlockNumber()
                || !Arrays.equals(fork.prevLineHash32, techTail.getBlockHash())) return "KEY_ROTATION_TECH_FORK_LINE";
        BlockEntry forkSourceEntry=canonicalChain.getBlock(c,session.getSourceBlockchainName(),session.getForkFromBlock());
        BlockEntry tipSourceEntry=blocks.getByNumber(c,session.getSourceBlockchainName(),session.getSourceTipBlock());
        if(forkSourceEntry==null||tipSourceEntry==null)return "KEY_ROTATION_SOURCE_BLOCK_MISSING";
        BchBlockEntry forkSource=BchBlockEntry.fromCoreContent(forkSourceEntry.getBlockBytes()), tipSource=BchBlockEntry.fromCoreContent(tipSourceEntry.getBlockBytes());
        byte[] oldBlockchain=Base64.getDecoder().decode(session.getOldBlockchainKey());
        if(!Arrays.equals(fork.parentBlockchainKey32,oldBlockchain))return "KEY_ROTATION_TECH_FORK_PARENT_KEY";
        if(fork.forkPointBlockNumber!=session.getForkFromBlock())return "KEY_ROTATION_TECH_FORK_POINT";
        if(!Arrays.equals(fork.forkPointBlockHash32,session.getForkFromHash()))return "KEY_ROTATION_TECH_FORK_POINT_HASH";
        if(fork.forkPointTimestampMs!=Math.multiplyExact(forkSource.timestamp,1000L))return "KEY_ROTATION_TECH_FORK_POINT_TIME";
        if(fork.parentTipBlockNumber!=session.getSourceTipBlock())return "KEY_ROTATION_TECH_FORK_TIP";
        if(!Arrays.equals(fork.parentTipBlockHash32,session.getSourceTipHash()))return "KEY_ROTATION_TECH_FORK_TIP_HASH";
        if(fork.parentTipTimestampMs!=Math.multiplyExact(tipSource.timestamp,1000L))return "KEY_ROTATION_TECH_FORK_TIP_TIME";
        if(fork.discardedBlocksCount!=session.getSourceTipBlock()-session.getForkFromBlock())return "KEY_ROTATION_TECH_FORK_DISCARDED";
        if(fork.reasonCode!=session.getReasonCode())return "KEY_ROTATION_TECH_FORK_REASON";
        if(!normalizeComment(fork.comment).equals(normalizeComment(session.getComment())))return "KEY_ROTATION_TECH_FORK_COMMENT";
        return null;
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
