package server.logic.ws_protocol.JSON.handlers.keyRotation;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainLocks;
import server.logic.ws_protocol.JSON.handlers.auth.SessionRevocationSupport;
import server.logic.ws_protocol.JSON.handlers.keyRotation.entyties.Net_KeyRotationStart_Request;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.DbController;
import shine.db.dao.BlockchainStateDAO;
import shine.db.dao.BlocksDAO;
import shine.db.dao.KeyRotationSessionsDAO;
import shine.db.entities.BlockEntry;
import shine.db.entities.BlockchainStateEntry;
import shine.db.entities.KeyRotationSessionEntry;
import shine.db.entities.KeyRotationStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Создаёт серверную ротацию сразу в COPYING_CHAIN.
 * До этого момента всё заполнение формы остаётся только локальным UI-состоянием.
 */
public final class Net_KeyRotationStart_Handler implements JsonMessageHandler {
    private final KeyRotationSessionsDAO rotations = KeyRotationSessionsDAO.getInstance();
    private final BlockchainStateDAO states = BlockchainStateDAO.getInstance();
    private final BlocksDAO blocks = BlocksDAO.getInstance();
    private final shine.db.dao.CanonicalChainResolver canonicalChain = shine.db.dao.CanonicalChainResolver.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_KeyRotationStart_Request req = (Net_KeyRotationStart_Request) baseReq;
        if (utils.config.ServerEnvironment.TEST_MODE)
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_DISABLED", "Смена ключей в test5511 отключена");
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        var freeCheck = KeyRotationApiSupport.denyFreeRotation(req, ctx.getLogin());
        if (freeCheck != null) return freeCheck;
        String login = ctx.getLogin().trim();
        String currentSessionId = ctx.getSessionId() == null ? "" : ctx.getSessionId().trim();
        if (currentSessionId.isEmpty()) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_SESSION_STALE",
                    "В текущем соединении отсутствует sessionId; войдите заново");
        }
        String ctxBlockchainName = ctx.getCurrentUser() != null ? ctx.getCurrentUser().getBlockchainName() : null;
        if (ctxBlockchainName == null || ctxBlockchainName.isBlank()) {
            return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_SESSION_STALE",
                    "В сессии отсутствует актуальный blockchainName; войдите заново");
        }

        final String newRoot;
        final String newBlockchain;
        final String newClient;
        final byte[] requestedForkHash;
        try {
            newRoot = KeyRotationApiSupport.normalizePublicKey32(req.getNewRootKey());
            newBlockchain = KeyRotationApiSupport.normalizePublicKey32(req.getNewBlockchainKey());
            newClient = KeyRotationApiSupport.normalizePublicKey32(req.getNewClientKey());
            requestedForkHash = KeyRotationApiSupport.parseHash32(req.getForkFromHash());
        } catch (IllegalArgumentException e) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_FIELDS", e.getMessage());
        }
        if (req.getReasonCode() < 1 || req.getReasonCode() > 4) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_REASON", "reasonCode должен быть 1..4");
        }
        String comment = req.getComment() == null ? "" : req.getComment();
        if (comment.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 1024) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_COMMENT_TOO_LONG", "Комментарий должен быть не длиннее 1024 UTF-8 байт");
        }
        if (req.getForkFromBlock() < 0) {
            return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_FORK_POINT", "forkFromBlock должен быть >= 0");
        }

        ReentrantLock lock = BlockchainLocks.lockFor(ctxBlockchainName);
        lock.lock();
        try (Connection c = DbController.getInstance().getConnection()) {
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                PdaSnapshot pda = loadPdaForUpdate(c, login);
                if (pda == null) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 404, "KEY_ROTATION_USER_NOT_FOUND", "Пользователь не найден в текущем Solana PDA state");
                }
                if (!KeyRotationStatus.NONE.name().equals(pda.rotationStatus)) {
                    KeyRotationSessionEntry active = rotations.getActiveByLogin(c, login);
                    c.rollback();
                    if (active != null
                            && sameStartRequest(active, newRoot, newBlockchain, newClient,
                            req.getForkFromBlock(), requestedForkHash, req.getReasonCode(), comment)) {
                        return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), active);
                    }
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_ALREADY_ACTIVE", "Смена ключей уже выполняется с другими параметрами");
                }
                if (!ctxBlockchainName.equals(pda.blockchainName)) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_SESSION_STALE",
                            "Активный blockchain изменился; обновите сессию и повторите");
                }

                String oldRoot = KeyRotationApiSupport.normalizePublicKey32(pda.rootKey);
                String oldBlockchain = KeyRotationApiSupport.normalizePublicKey32(pda.blockchainKey);
                String oldClient = KeyRotationApiSupport.normalizePublicKey32(pda.clientKey);
                try {
                    KeyRotationApiSupport.requireKeysChangedAndDistinct(
                            oldRoot, oldBlockchain, oldClient, newRoot, newBlockchain, newClient);
                } catch (IllegalArgumentException e) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_NEW_KEYS", e.getMessage());
                }

                BlockchainStateEntry state = states.getByBlockchainName(c, pda.blockchainName);
                if (state == null || state.getLastBlockHash() == null || state.getLastBlockHash().length != 32) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_CHAIN_STATE_MISSING", "Не найдено корректное текущее состояние блокчейна");
                }
                if (req.getForkFromBlock() > state.getLastBlockNumber()) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_FORK_POINT", "Точка fork находится после текущего tip");
                }
                BlockEntry forkBlock = canonicalChain.getBlock(c, pda.blockchainName, req.getForkFromBlock());
                if (forkBlock == null || forkBlock.getBlockHash() == null || forkBlock.getBlockHash().length != 32) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 404, "KEY_ROTATION_FORK_BLOCK_NOT_FOUND", "Выбранный блок не найден на сервере");
                }
                if (!KeyRotationApiSupport.hashesEqual(forkBlock.getBlockHash(), requestedForkHash)) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 409, "KEY_ROTATION_FORK_HASH_MISMATCH", "Хэш выбранного блока не совпадает с сервером");
                }

                final String candidateName;
                try {
                    candidateName = KeyRotationApiSupport.nextBlockchainName(login, pda.blockchainName);
                } catch (IllegalArgumentException e) {
                    c.rollback();
                    return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_BLOCKCHAIN_NAME", e.getMessage());
                }

                KeyRotationSessionEntry entry = new KeyRotationSessionEntry();
                entry.setLogin(login);
                entry.setSourceBlockchainName(pda.blockchainName);
                entry.setCandidateBlockchainName(candidateName);
                entry.setOldRootKey(oldRoot);
                entry.setOldBlockchainKey(oldBlockchain);
                entry.setOldClientKey(oldClient);
                entry.setNewRootKey(newRoot);
                entry.setNewBlockchainKey(newBlockchain);
                entry.setNewClientKey(newClient);
                entry.setForkFromBlock(req.getForkFromBlock());
                entry.setForkFromHash(requestedForkHash);
                entry.setSourceTipBlock(state.getLastBlockNumber());
                entry.setSourceTipHash(state.getLastBlockHash());
                entry.setReasonCode(req.getReasonCode());
                entry.setComment(comment);
                entry.setProgressCurrent(0);
                entry.setProgressTotal(1); // segmented fork publishes only TECH_FORK

                KeyRotationSessionEntry created = rotations.createCopyingSession(c, entry);
                List<String> revokedSessionIds = SessionRevocationSupport
                        .deleteOtherSessions(c, login, currentSessionId);
                c.commit();
                SessionRevocationSupport.revokeConnections(
                        revokedSessionIds,
                        "key_rotation_started",
                        "Session closed because key rotation started"
                );
                return KeyRotationApiSupport.response(req.getOp(), req.getRequestId(), created);
            } catch (ArithmeticException e) {
                c.rollback();
                return NetExceptionResponseFactory.error(req, 400, "KEY_ROTATION_BAD_FORK_POINT", "Слишком большой номер блока");
            } catch (Exception e) {
                c.rollback();
                return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_START_FAILED", "Не удалось запустить смену ключей");
            } finally {
                c.setAutoCommit(oldAutoCommit);
            }
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "KEY_ROTATION_START_FAILED", "Не удалось открыть транзакцию смены ключей");
        } finally {
            lock.unlock();
        }
    }


    private static boolean sameStartRequest(KeyRotationSessionEntry active,
                                            String newRoot, String newBlockchain, String newClient,
                                            int forkFromBlock, byte[] forkFromHash, short reasonCode, String comment) {
        return active != null
                && java.util.Objects.equals(active.getNewRootKey(), newRoot)
                && java.util.Objects.equals(active.getNewBlockchainKey(), newBlockchain)
                && java.util.Objects.equals(active.getNewClientKey(), newClient)
                && active.getForkFromBlock() == forkFromBlock
                && java.util.Arrays.equals(active.getForkFromHash(), forkFromHash)
                && active.getReasonCode() == reasonCode
                && java.util.Objects.equals(active.getComment() == null ? "" : active.getComment(), comment == null ? "" : comment);
    }

    private static PdaSnapshot loadPdaForUpdate(Connection c, String login) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT root_key, blockchain_key, client_key, blockchain_name, rotation_status
                FROM solana_user_pda_current
                WHERE normalized_login = LOWER(BTRIM(?))
                FOR UPDATE
                """)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new PdaSnapshot(
                        rs.getString("root_key"),
                        rs.getString("blockchain_key"),
                        rs.getString("client_key"),
                        rs.getString("blockchain_name"),
                        rs.getString("rotation_status")
                );
            }
        }
    }

    private record PdaSnapshot(String rootKey, String blockchainKey, String clientKey,
                               String blockchainName, String rotationStatus) { }
}
