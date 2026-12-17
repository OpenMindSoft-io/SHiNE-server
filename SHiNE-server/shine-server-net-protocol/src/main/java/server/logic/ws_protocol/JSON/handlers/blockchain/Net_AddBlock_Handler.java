package server.logic.ws_protocol.JSON.handlers.blockchain;

import blockchain.BchBlockEntry;
import blockchain.BchCryptoVerifier;
import blockchain.MsgSubType;
import blockchain.CoreContentContainer;
import blockchain.body.BodyHasLine;
import blockchain.body.BodyHasTarget;
import blockchain.body.ConnectionBody;
import blockchain.body.CreateChannelBody;
import blockchain.body.HeaderBody;
import blockchain.body.ForkBody;
import blockchain.body.StatusActionBody;
import blockchain.body.TextReplyBody;
import blockchain.body.TextLineBody;
import blockchain.body.UserParamBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Exception_Response;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainLocks;
import server.sync.BlockchainResyncGuard;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainWriter;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.LineContinuity;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_AddBlock_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_AddBlock_Response;
import server.logic.ws_protocol.JSON.handlers.channels.ChannelMetaTextParser;
import server.logic.ws_protocol.JSON.handlers.channels.ChannelNamesStateBootstrapper;
import server.logic.ws_protocol.JSON.handlers.channels.UserCountersSupport;
import server.logic.ws_protocol.WireCodes;
import server.sync.ArweavePublishSignal;
import shine.db.channels.ChannelNameRules;
import shine.db.dao.BlockchainStateDAO;
import shine.db.dao.BlocksDAO;
import shine.db.dao.BlockPublicationsDAO;
import shine.db.dao.CanonicalChainResolver;
import shine.db.dao.ChannelNameStateDAO;
import shine.db.dao.CurrentUsersDAO;
import shine.db.dao.SolanaUserPdaCurrentDAO;
import shine.db.entities.SolanaUserPdaCurrentEntry;
import shine.db.dao.UserNotificationsStateDAO;
import shine.db.dao.UserParamsDAO;
import shine.db.entities.BlockchainStateEntry;
import shine.db.entities.BlockEntry;
import shine.db.entities.ChannelNameStateEntry;
import shine.db.entities.CurrentUserEntry;
import shine.db.entities.UserNotificationEntry;
import shine.db.entities.UserParamEntry;
import utils.blockchain.BlockchainNameUtil;

import java.util.Arrays;
import java.util.List;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Net_AddBlock_Handler — единый хэндлер добавления блока (JSON).
 *
 * Изменение (v3):
 * - ВСЕ ошибки теперь возвращаются в стандартном формате Net_Exception_Response:
 *   status != 200, payload: { code, message, serverLastGlobalNumber, serverLastGlobalHash }
 * - Успех — как и раньше Net_AddBlock_Response (status=200).
 */
public final class Net_AddBlock_Handler implements JsonMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(Net_AddBlock_Handler.class);

    private static long resolveChainLimit(String blockchainName) throws SQLException {
        SolanaUserPdaCurrentEntry current = SolanaUserPdaCurrentDAO.getInstance().getByBlockchainName(blockchainName);
        return current == null ? 0L : current.getPaidLimitBytes();
    }

    private final BlocksDAO blocksDAO = BlocksDAO.getInstance();
    private final CanonicalChainResolver canonicalChain = CanonicalChainResolver.getInstance();
    private final BlockchainStateDAO stateDAO = BlockchainStateDAO.getInstance();
    private final CurrentUsersDAO currentUsersDAO = CurrentUsersDAO.getInstance();
    private final UserParamsDAO userParamsDAO = UserParamsDAO.getInstance();
    private final ChannelNameStateDAO channelNameStateDAO = ChannelNameStateDAO.getInstance();

    private final BlockchainWriter dbWriter = new BlockchainWriter(
            blocksDAO, stateDAO, userParamsDAO, channelNameStateDAO, UserNotificationsStateDAO.getInstance());

    public Net_AddBlock_Handler() {
        ChannelNamesStateBootstrapper.bootstrapOrFailFast();
    }

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {

        Net_AddBlock_Request req = (Net_AddBlock_Request) baseReq;

        String blockchainName = req.getBlockchainName();
        if (blockchainName == null || blockchainName.isBlank()) {
            return error(req, WireCodes.Status.BAD_REQUEST, "empty_blockchain_name", 0, "");
        }
        try {
            blockchain.CoreContentTransport.requireApp(CoreContentContainer.unpack(decodeBase64(req.getBlockBytesB64())).core());
        } catch (blockchain.CoreContentTransport.WrongAppNamespace e) {
            return error(req, 422, "WRONG_APP_NAMESPACE", -1, "");
        } catch (IllegalArgumentException e) {
            return error(req, 400, "bad_block_format", -1, "");
        }
        if (BlockchainResyncGuard.isBlockedForExternalAddBlock(blockchainName)) {
            BlockchainStateEntry currentState = null;
            try {
                currentState = stateDAO.getByBlockchainName(blockchainName);
            } catch (Exception ignored) {
            }
            int lastNum = currentState != null ? currentState.getLastBlockNumber() : -1;
            String lastHash = currentState != null ? toHex(currentState.getLastBlockHash()) : "";
            return error(req, 423, "chain_resync_in_progress",
                    lastNum,
                    lastHash);
        }
        ReentrantLock lock = BlockchainLocks.lockFor(blockchainName);
        lock.lock();
        try {
            try {
                if (isKeyRotationActive(blockchainName)) {
                    BlockchainStateEntry currentState = stateDAO.getByBlockchainName(blockchainName);
                    int lastNum = currentState != null ? currentState.getLastBlockNumber() : -1;
                    String lastHash = currentState != null ? toHex(currentState.getLastBlockHash()) : "";
                    return error(req, 423, "key_rotation_in_progress", lastNum, lastHash);
                }
            } catch (Exception e) {
                log.error("AddBlock: не удалось проверить key rotation status для {}", blockchainName, e);
                return error(req, WireCodes.Status.INTERNAL_ERROR, "key_rotation_check_failed", -1, "");
            }

            AddBlockResult r = addBlock(
                    blockchainName,
                    req.getBlockNumber(),        // старое поле, пока оставляем
                    req.getPrevBlockHash(),      // старое поле, пока оставляем
                    req.getBlockBytesB64(),
                    true,
                    true,
                    false
            );

            // ✅ УСПЕХ: как раньше
            if (r.isOk()) {
                Net_AddBlock_Response resp = new Net_AddBlock_Response();
                resp.setOp(req.getOp());
                resp.setRequestId(req.getRequestId());
                resp.setStatus(WireCodes.Status.OK);

                resp.setReasonCode(null);
                resp.setServerLastGlobalNumber(r.serverLastBlockNumber);
                resp.setServerLastGlobalHash(r.serverLastBlockHashHex);
                try {
                    int dash = blockchainName.lastIndexOf('-');
                    BlockPublicationsDAO.Row publication = BlockPublicationsDAO.getInstance().get(
                    blockchainName.substring(0, dash), Integer.parseInt(blockchainName.substring(dash + 1)), r.acceptedBlockNumber);
                    if (publication != null) {
                        resp.setBlockNumber(publication.number());
                        resp.setCoreHash(toHex(publication.coreHash()));
                        resp.setContentHash(toHex(publication.contentHash()));
                        resp.setPublicationStatus(publication.status());
                    }
                    resp.setAlreadyPresent(r.alreadyPresent);
                } catch (Exception e) { log.warn("Cannot read publication status for accepted block", e); }

                return resp;
            }

            // ✅ ОШИБКА: стандартный формат (code + message) + доп.поля для ресинка
            return error(req, r.httpStatus, r.reasonCode, r.serverLastBlockNumber, r.serverLastBlockHashHex);

        } finally {
            lock.unlock();
        }
    }

    private Net_Response error(Net_AddBlock_Request req,
                               int status,
                               String reasonCode,
                               int serverLastNum,
                               String serverLastHashHex) {

        AddBlockExceptionResponse resp = new AddBlockExceptionResponse();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(status);

        // code — машинный
        resp.setCode(reasonCode != null ? reasonCode : "add_block_error");
        // message — человеческий (можешь улучшать тексты как угодно)
        resp.setMessage(humanMessage(reasonCode));

        // полезно клиенту для ресинка
        resp.setServerLastGlobalNumber(serverLastNum);
        resp.setServerLastGlobalHash(serverLastHashHex);
        if ("pending_publication_limit".equals(reasonCode)) {
            try {
                String chain = req.getBlockchainName(); int dash = chain.lastIndexOf('-');
                var pending = BlockPublicationsDAO.getInstance().pending(chain.substring(0,dash), Integer.parseInt(chain.substring(dash+1)), 1);
                if (!pending.isEmpty()) {
                    resp.setMissingPublicationBlockNumber(pending.get(0).number());
                    resp.setMissingPublicationCoreHash(toHex(pending.get(0).coreHash()));
                    resp.setPublicationStatus(pending.get(0).status());
                    resp.setRetryAfter(30);
                }
            } catch (Exception e) { log.warn("Cannot read oldest pending publication", e); }
        }

        return resp;
    }

    private boolean isKeyRotationActive(String blockchainName) throws java.sql.SQLException {
        String login = BlockchainNameUtil.loginFromBlockchainName(blockchainName);
        if (login == null || login.isBlank()) return false;
        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     SELECT rotation_status
                     FROM solana_user_pda_current
                     WHERE normalized_login = LOWER(BTRIM(?))
                     LIMIT 1
                     """)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && !"NONE".equals(rs.getString(1));
            }
        }
    }

    private static String humanMessage(String code) {
        if (code == null) return "Ошибка добавления блока";
        return switch (code) {
            case "empty_blockchain_name" -> "Пустое имя блокчейна";
            case "bad_blockchain_name" -> "Некорректное имя блокчейна";
            case "db_error" -> "Ошибка базы данных";
            case "blockchain_state_not_found" -> "Состояние блокчейна не найдено";
            case "state_last_hash_invalid" -> "Повреждено состояние блокчейна: неверный last_block_hash";
            case "bad_block_base64" -> "Некорректный base64 блока";
            case "limit_exceeded" -> "Превышен лимит размера блокчейна";
            case "pending_publication_limit" -> "Слишком много блоков ожидают публикации в Turbo";
            case "block_number_conflict" -> "Номер блока уже занят другой подписанной парой";
            case "limit_check_failed" -> "Ошибка проверки лимита размера";
            case "WRONG_APP_NAMESPACE" -> "Блок принадлежит другой сети SHiNE";
            case "bad_block_format" -> "Некорректный формат блока";
            case "bad_block_body" -> "Некорректное тело блока";
            case "header_v1_required" -> "Для нового блокчейна требуется HEADER 1.0 с типом аккаунта";
            case "previous_account_not_found" -> "Указанный предыдущий аккаунт не найден";
            case "primary_vote_not_allowed" -> "Подтверждать официальность могут только разные основные аккаунты";
            case "shine_vote_not_allowed" -> "Подтверждать сияние может только сияющий основной аккаунт другого основного аккаунта, принимающего подтверждения";
            case "personal_relation_not_allowed" -> "Этот тип связи недоступен для данных типов аккаунтов";
            case "shine_declaration_not_allowed" -> "Этот тип аккаунта не может объявлять себя сияющим";
            case "account_type_immutable" -> "Тип аккаунта зафиксирован в HEADER и не может быть изменён";
            case "header_login_mismatch" -> "HEADER должен содержать имя точно в регистре регистрации";
            case "header_identity_lookup_failed" -> "Не удалось проверить регистрационное имя HEADER";
            case "bad_channel_name" -> "Некорректное название канала";
            case "bad_block_number" -> "Некорректный номер блока";
            case "req_global_mismatch" -> "Номер блока в запросе не совпадает с номером в блоке";
            case "bad_prev_hash" -> "Некорректный prevHash (цепочка не совпадает)";
            case "bad_blockchain_key_len" -> "Некорректный ключ блокчейна в состоянии (ожидалось 32 байта)";
            case "signature_verify_failed" -> "Ошибка проверки подписи блока";
            case "bad_signature" -> "Некорректная подпись блока";
            case "prev_line_block_not_found", "line_root_not_found" -> "Не найден root/prev блок логической линии";
            case "bad_line_code" -> "Некорректный код логической линии";
            case "bad_line_root" -> "Некорректный root логической линии";
            case "bad_line_state" -> "Повреждено состояние логической линии";
            case "bad_prev_line_number" -> "Блок не продолжает текущий хвост логической линии";
            case "bad_prev_line_hash" -> "Некорректный prevLineHash";
            case "unsupported_line_body" -> "Этот body не поддерживает логическую линию";
            case "db_error_prev_line_check", "db_error_line_check" -> "Ошибка БД при проверке логической линии";
            case "channel_name_already_exists" -> "Такое название канала уже занято";
            case "repost_disabled" -> "Репосты временно отключены до будущей реализации";
            case "entrypoint_edit_forbidden" -> "TEXT_ENTRYPOINT нельзя редактировать через TEXT_EDIT_POST";
            case "status_confirmed_target_must_be_status_action" -> "STATUS_CONFIRMED должен ссылаться на STATUS_ACTION";
            case "status_action_target_not_allowed" -> "Этот STATUS_ACTION нельзя ставить на выбранный тип материала";
            case "internal_error" -> "Внутренняя ошибка сервера при записи блока";
            case "chain_resync_in_progress" -> "Цепочка сейчас пересинхронизируется";
            case "key_rotation_in_progress" -> "Сейчас выполняется смена ключей; обычные новые блоки временно запрещены";
            case "key_rotation_check_failed" -> "Не удалось проверить состояние смены ключей";
            default -> "Ошибка: " + code;
        };
    }

    private AddBlockResult addBlock(
            String blockchainName,
            int globalNumberFromReq,
            String prevGlobalHashHexFromReq,
            String blockBytesB64,
            boolean replicateAfterWrite,
            boolean publishToArweave,
            boolean replayMode
    ) {
        if (blockchainName == null || blockchainName.isBlank()) {
            log.warn("AddBlock: пустой blockchainName (reqGlobalNumber={})", globalNumberFromReq);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "empty_blockchain_name", 0, "");
        }

        String login = BlockchainNameUtil.loginFromBlockchainName(blockchainName);
        if (login == null || login.isBlank()) {
            log.warn("AddBlock: плохой blockchainName='{}' => login не получился (reqGlobalNumber={})",
                    blockchainName, globalNumberFromReq);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_blockchain_name", 0, "");
        }

        // 1) state обязателен
        BlockchainStateEntry st;
        try {
            st = stateDAO.getByBlockchainName(blockchainName);
        } catch (Exception e) {
            log.error("AddBlock: ошибка БД при чтении blockchain_state (login={}, blockchainName={}, reqGlobalNumber={})",
                    login, blockchainName, globalNumberFromReq, e);
            return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "db_error", 0, "");
        }

        if (st == null) {
            // Runtime-проекция могла отсутствовать у пользователей, зарегистрированных
            // ранней версией free-регистрации. Восстанавливаем только для точно
            // существующего владельца этой цепочки; сам блок всё равно проходит
            // полную проверку ключа и подписи ниже.
            try {
                CurrentUserEntry user = currentUsersDAO.getByBlockchainName(blockchainName);
                if (user != null) {
                    BlockchainStateEntry recovered = new BlockchainStateEntry();
                    recovered.setBlockchainName(user.getBlockchainName());
                    recovered.setLogin(user.getLogin());
                    recovered.setBlockchainKey(user.getBlockchainKey());
                    recovered.setSizeLimit(Math.max(0L, resolveChainLimit(user.getBlockchainName())));
                    recovered.setFileSizeBytes(0L);
                    recovered.setLastBlockNumber(-1);
                    recovered.setLastBlockHash(new byte[32]);
                    recovered.setUpdatedAtMs(System.currentTimeMillis());
                    stateDAO.insertIfMissing(recovered);
                    st = stateDAO.getByBlockchainName(blockchainName);
                    if (st != null) {
                        log.warn("AddBlock: восстановлена отсутствующая blockchain_state для login={}, blockchainName={}",
                                user.getLogin(), blockchainName);
                    }
                }
            } catch (Exception e) {
                log.error("AddBlock: не удалось восстановить blockchain_state (login={}, blockchainName={})",
                        login, blockchainName, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "db_error", 0, "");
            }
        }

        if (st == null) {
            log.warn("AddBlock: blockchain_state_not_found (login={}, blockchainName={}, reqGlobalNumber={})",
                    login, blockchainName, globalNumberFromReq);
            return new AddBlockResult(WireCodes.Status.NOT_FOUND, "blockchain_state_not_found", -1, "");
        }

        final int serverLastNum = st.getLastBlockNumber();

        final byte[] serverLastHash32;
        try {
            serverLastHash32 = (serverLastNum < 0)
                    ? new byte[32]
                    : require32OrThrow(st.getLastBlockHash(), "state.last_block_hash is null/invalid");
        } catch (Exception e) {
            // ✅ Раньше тут мог вылететь неожиданный 500 через внешний try/catch.
            log.error("AddBlock: state_last_hash_invalid (login={}, blockchainName={}, serverLastNum={})",
                    login, blockchainName, serverLastNum, e);
            return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "state_last_hash_invalid", serverLastNum, "");
        }

        final String serverLastHashHex = toHex(serverLastHash32);

        // 2) decode block
        final byte[] blockBytes;
        try {
            blockBytes = decodeBase64(blockBytesB64);
        } catch (Exception e) {
            log.warn("AddBlock: некорректный base64 блока (login={}, blockchainName={}, reqGlobalNumber={})",
                    login, blockchainName, globalNumberFromReq, e);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_block_base64", serverLastNum, serverLastHashHex);
        }
        try {
            blockchain.CoreContentTransport.requireApp(CoreContentContainer.unpack(blockBytes).core());
        } catch (blockchain.CoreContentTransport.WrongAppNamespace e) {
            return new AddBlockResult(422, "WRONG_APP_NAMESPACE", serverLastNum, serverLastHashHex);
        } catch (IllegalArgumentException e) {
            return new AddBlockResult(400, "bad_block_format", serverLastNum, serverLastHashHex);
        }
        if (publishToArweave && !replayMode && globalNumberFromReq >= 0 && globalNumberFromReq <= serverLastNum) {
            try {
                BlockEntry existing = blocksDAO.getByNumber(blockchainName, globalNumberFromReq);
                if (existing != null && Arrays.equals(existing.getBlockBytes(), blockBytes)) {
                    return new AddBlockResult(200, null, serverLastNum, serverLastHashHex, globalNumberFromReq, true);
                }
                if (existing != null) return new AddBlockResult(409, "block_number_conflict", serverLastNum, serverLastHashHex);
            } catch (Exception e) { return new AddBlockResult(500, "db_error", serverLastNum, serverLastHashHex); }
        }
        if (publishToArweave && !replayMode) {
            try {
                if (BlockPublicationsDAO.getInstance().pending(login, Integer.parseInt(blockchainName.substring(blockchainName.lastIndexOf('-') + 1)), 16).size() >= 16) {
                    return new AddBlockResult(429, "pending_publication_limit", serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) { return new AddBlockResult(500, "db_error", serverLastNum, serverLastHashHex); }
        }

        // 3) лимит (оставляем как было)
        try {
            long oldSize = st.getFileSizeBytes();
            // Current synced Solana PDA is authoritative; free users have no PDA.
            long limit = resolveChainLimit(blockchainName);
            if (limit != st.getSizeLimit()) {
                stateDAO.updateSizeLimit(blockchainName, limit);
                st.setSizeLimit(limit);
            }
            long newSize = safeAdd(oldSize, blockBytes.length);

            if (limit > 0 && newSize > limit) {
                log.warn("AddBlock: limit_exceeded (login={}, blockchainName={}, oldSize={}, addLen={}, newSize={}, limit={})",
                        login, blockchainName, oldSize, blockBytes.length, newSize, limit);
                return new AddBlockResult(413, "limit_exceeded", serverLastNum, serverLastHashHex);
            }
        } catch (Exception e) {
            log.error("AddBlock: limit_check_failed (login={}, blockchainName={})", login, blockchainName, e);
            return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "limit_check_failed", serverLastNum, serverLastHashHex);
        }

        // 4) parse block
        final BchBlockEntry block;
        try {
            block = BchBlockEntry.fromCoreContent(blockBytes);
        } catch (Exception e) {
            log.warn("AddBlock: не удалось распарсить BchBlockEntry (login={}, blockchainName={}, bytesLen={})",
                    login, blockchainName, blockBytes.length, e);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_block_format", serverLastNum, serverLastHashHex);
        }

        // Подписанные App/n/l и обе подписи уже проверены парсером пары.

        // body.check()
        try {
            block.body.check();
        } catch (Exception e) {
            log.warn("AddBlock: body.check() не прошёл (login={}, blockchainName={}, blockNumber={}, type={}, ver={})",
                    login, blockchainName, block.blockNumber, (block.type & 0xFFFF), (block.version & 0xFFFF), e);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_block_body", serverLastNum, serverLastHashHex);
        }

        // Canonical chain bootstrap: block #0 is always HEADER.
        if (serverLastNum == -1) {
            if (!(block.body instanceof HeaderBody headerBody)) {
                return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "header_required_as_block_zero", serverLastNum, serverLastHashHex);
            }
            // HEADER фиксирует написание из регистрационной записи, а не lower-case имя цепочки.
            // Проверка точная: другой регистр не может создать альтернативное "официальное" имя.
            try {
                if (headerBody.version != HeaderBody.VER)
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "header_v1_required", serverLastNum, serverLastHashHex);
                if (publishToArweave) {
                    for (String previous : headerBody.previousAccounts) {
                        if (currentUsersDAO.getByLogin(previous) == null)
                            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "previous_account_not_found", serverLastNum, serverLastHashHex);
                    }
                }
                CurrentUserEntry registeredOwner = currentUsersDAO.getByLogin(login);
                if (registeredOwner == null || !headerBody.login.equals(registeredOwner.getLogin())
                        || !login.equalsIgnoreCase(registeredOwner.getLogin())) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "header_login_mismatch", serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) {
                log.error("AddBlock: cannot verify registered HEADER login for {}", blockchainName, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "header_identity_lookup_failed", serverLastNum, serverLastHashHex);
            }
        } else if (block.body instanceof HeaderBody) {
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "header_must_be_block_zero", serverLastNum, serverLastHashHex);
        }

        // Репосты временно отключены до будущей реализации.
        // Точка возврата: docs/Future_Features/2026-05-24_1140_репосты_в_каналах_и_тредах.md
        if ((block.type & 0xFFFF) == 1
                && (block.subType & 0xFFFF) == (MsgSubType.TEXT_REPOST & 0xFFFF)) {
            log.warn("AddBlock: repost_disabled (login={}, blockchainName={}, blockNumber={})",
                    login, blockchainName, block.blockNumber);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "repost_disabled", serverLastNum, serverLastHashHex);
        }

        ChannelNameStateEntry channelNameStateEntry = null;
        ChannelNameStateEntry channelMetaUpdateEntry = null;
        if (block.body instanceof CreateChannelBody createChannelBody) {
            int channelTypeCode = Short.toUnsignedInt(createChannelBody.channelTypeCode);
            int channelTypeVersion = Short.toUnsignedInt(createChannelBody.channelTypeVersion);
            final String normalizedName;
            final String slug;
            try {
                String historicalName = ChannelNameRules.normalizeDisplayName(createChannelBody.channelName);
                boolean legacyReplayName = replayMode
                        && historicalName.codePointCount(0, historicalName.length())
                        < CreateChannelBody.MIN_NAME_LENGTH_FOR_CREATE;
                if (legacyReplayName) {
                    // Только воспроизведение старых подписанных DataItem: не ломаем ресинк истории.
                    // Новый AddBlock (replayMode=false) обязательно проверяет минимум 4 символа.
                    normalizedName = historicalName;
                } else {
                    createChannelBody.checkForCreate();
                    normalizedName = channelTypeCode == (CreateChannelBody.CHANNEL_TYPE_PERSONAL & 0xFFFF)
                            ? ChannelNameRules.requireValidDisplayNameForCreate(createChannelBody.channelName)
                            : ChannelNameRules.requireValidPublicDisplayNameForCreate(createChannelBody.channelName);
                }
                slug = ChannelNameRules.toCanonicalSlug(normalizedName);
                if (!replayMode && "stories".equals(slug)) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "reserved_channel_name", serverLastNum, serverLastHashHex);
                }
            } catch (IllegalArgumentException badName) {
                return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_channel_name", serverLastNum, serverLastHashHex);
            }

            try {
                if (!replayMode && channelNameStateDAO.existsByOwnerTypeAndSlug(blockchainName, channelTypeCode, slug)) {
                    return new AddBlockResult(409, "channel_name_already_exists", serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) {
                log.error("AddBlock: channel_name_check_failed (blockchainName={}, channelName={})",
                        blockchainName, createChannelBody.channelName, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
            }

            String displayName = normalizedName;
            String channelDescription = createChannelBody.channelDescription == null
                    ? ""
                    : ChannelNameRules.normalizeDisplayName(createChannelBody.channelDescription);
            String avaAr = "";
            String avaPr = "";
            long avaSize = 0L;
            long metaUpdatedAtMs = 0L;
            if (channelTypeCode == (CreateChannelBody.CHANNEL_TYPE_PUBLIC & 0xFFFF)) {
                try {
                    ChannelMetaTextParser.Parsed createMeta = ChannelMetaTextParser.parseStrict(channelDescription, normalizedName);
                    displayName = createMeta.title();
                    channelDescription = createMeta.description();
                    avaAr = createMeta.avaAr();
                    avaPr = createMeta.avaPr();
                    avaSize = createMeta.avaSize();
                    metaUpdatedAtMs = block.timestamp * 1000L;
                } catch (IllegalArgumentException e) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, e.getMessage(), serverLastNum, serverLastHashHex);
                }
            }

            channelNameStateEntry = new ChannelNameStateEntry();
            channelNameStateEntry.setSlug(slug);
            channelNameStateEntry.setDisplayName(displayName);
            channelNameStateEntry.setChannelDescription(channelDescription);
            channelNameStateEntry.setAvaAr(avaAr);
            channelNameStateEntry.setAvaPr(avaPr);
            channelNameStateEntry.setAvaSize(avaSize);
            channelNameStateEntry.setMetaUpdatedAtMs(metaUpdatedAtMs);
            channelNameStateEntry.setOwnerLogin(login);
            channelNameStateEntry.setOwnerBlockchainName(blockchainName);
            channelNameStateEntry.setChannelTypeCode(channelTypeCode);
            channelNameStateEntry.setChannelTypeVersion(channelTypeVersion);
            channelNameStateEntry.setChannelRootBlockNumber(block.blockNumber);
            channelNameStateEntry.setChannelRootBlockHash(block.getHash32());
            channelNameStateEntry.setCreatedAtMs(block.timestamp * 1000L);

            // Chat200 group projection intentionally retired; legacy helpers remain @Deprecated only.
        } else if ((block.type & 0xFFFF) == 1
                && (block.subType & 0xFFFF) == (MsgSubType.TEXT_CHANNEL_META & 0xFFFF)
                && block.body instanceof TextLineBody metaBody) {
            int lineCode = metaBody.lineCode();
            if (lineCode <= 0) {
                return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_channel_meta_line", serverLastNum, serverLastHashHex);
            }
            ExistingChannelState existingChannel;
            try {
                existingChannel = loadExistingChannelState(blockchainName, lineCode);
            } catch (Exception e) {
                log.error("AddBlock: channel_meta_lookup_failed (login={}, blockchainName={}, lineCode={})",
                        login, blockchainName, lineCode, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
            }
            if (existingChannel == null) {
                return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "channel_not_found", serverLastNum, serverLastHashHex);
            }
            ChannelMetaTextParser.Parsed parsedMeta;
            try {
                parsedMeta = ChannelMetaTextParser.parseStrict(metaBody.message, existingChannel.slug);
            } catch (IllegalArgumentException e) {
                return new AddBlockResult(WireCodes.Status.BAD_REQUEST, e.getMessage(), serverLastNum, serverLastHashHex);
            }
            channelMetaUpdateEntry = new ChannelNameStateEntry();
            channelMetaUpdateEntry.setOwnerLogin(login);
            channelMetaUpdateEntry.setOwnerBlockchainName(blockchainName);
            channelMetaUpdateEntry.setChannelRootBlockNumber(lineCode);
            channelMetaUpdateEntry.setDisplayName(parsedMeta.title());
            channelMetaUpdateEntry.setChannelDescription(parsedMeta.description());
            channelMetaUpdateEntry.setAvaAr(parsedMeta.avaAr());
            channelMetaUpdateEntry.setAvaPr(parsedMeta.avaPr());
            channelMetaUpdateEntry.setAvaSize(parsedMeta.avaSize());
            channelMetaUpdateEntry.setMetaUpdatedAtMs(block.timestamp * 1000L);
        }

        if ((block.type & 0xFFFF) == 1
                && (block.subType & 0xFFFF) == (MsgSubType.TEXT_CHANNEL_DELETE & 0xFFFF)
                && block.body instanceof TextLineBody deleteBody && deleteBody.lineCode() == 0 && !replayMode) {
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "cannot_delete_publications", serverLastNum, serverLastHashHex);
        }

        if ((block.type & 0xFFFF) == 1
                && (block.subType & 0xFFFF) == (MsgSubType.TEXT_EDIT_POST & 0xFFFF)) {
            try {
                String editError = validateEditPostTarget(blockchainName, block);
                if (editError != null) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, editError, serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) {
                log.error("AddBlock: edit_post_target_check_failed (login={}, blockchainName={}, blockNumber={})",
                        login, blockchainName, block.blockNumber, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
            }
        }

        if ((block.type & 0xFFFF) == 1
                && (block.subType & 0xFFFF) == (MsgSubType.TEXT_EDIT_REPLY & 0xFFFF)) {
            try {
                String editError = validateEditReplyTarget(blockchainName, block);
                if (editError != null) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, editError, serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) {
                log.error("AddBlock: edit_reply_target_check_failed (login={}, blockchainName={}, blockNumber={})",
                        login, blockchainName, block.blockNumber, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
            }
        }

        if ((block.type & 0xFFFF) == 5) {
            try {
                String statusError = validateStatusActionTarget(block);
                if (statusError != null) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, statusError, serverLastNum, serverLastHashHex);
                }
            } catch (Exception e) {
                log.error("AddBlock: status_action_target_check_failed (login={}, blockchainName={}, blockNumber={})",
                        login, blockchainName, block.blockNumber, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
            }
        }

        // 4.2) запрет дырок: blockNumber строго last+1
        int expectedBlockNumber = serverLastNum + 1;
        if (block.blockNumber != expectedBlockNumber) {
            log.warn("AddBlock: bad_block_number (login={}, blockchainName={}, пришёл={}, ожидали={}, serverLastNum={})",
                    login, blockchainName, block.blockNumber, expectedBlockNumber, serverLastNum);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_block_number", serverLastNum, serverLastHashHex);
        }

        // (временная совместимость) req.globalNumber должен совпасть с block.blockNumber
        if (globalNumberFromReq != block.blockNumber) {
            log.warn("AddBlock: req_global_mismatch (login={}, blockchainName={}, reqGlobal={}, blockNumber={})",
                    login, blockchainName, globalNumberFromReq, block.blockNumber);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "req_global_mismatch", serverLastNum, serverLastHashHex);
        }

        // 4.3) проверка цепочки по prevHash32
        if (!Arrays.equals(block.prevHash32, serverLastHash32)) {
            log.warn("AddBlock: bad_prev_hash (login={}, blockchainName={}, blockNumber={}, clientPrev={}, serverPrev={})",
                    login, blockchainName, block.blockNumber, toHex(block.prevHash32), serverLastHashHex);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_prev_hash", serverLastNum, serverLastHashHex);
        }

        // 5) pubKey
        final byte[] pubKey32 = st.getBlockchainKeyBytes();
        if (pubKey32 == null || pubKey32.length != 32) {
            log.warn("AddBlock: bad_blockchain_key_len (login={}, blockchainName={}, blockNumber={}, keyLen={})",
                    login, blockchainName, block.blockNumber, (pubKey32 == null ? -1 : pubKey32.length));
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_blockchain_key_len", serverLastNum, serverLastHashHex);
        }

        if (serverLastNum == -1 && block.body instanceof HeaderBody headerBody
                && !Arrays.equals(headerBody.initialBlockchainKey32, pubKey32)) {
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "header_initial_key_mismatch", serverLastNum, serverLastHashHex);
        }

        // 6) ANS-104 Ed25519 подпись и owner
        boolean sigOk;
        try {
            sigOk = BchCryptoVerifier.verifyBlock(block, pubKey32);
        } catch (Exception e) {
            log.warn("AddBlock: signature_verify_failed (login={}, blockchainName={}, blockNumber={})",
                    login, blockchainName, block.blockNumber, e);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "signature_verify_failed", serverLastNum, serverLastHashHex);
        }

        if (!sigOk) {
            log.warn("AddBlock: bad_signature (login={}, blockchainName={}, blockNumber={})",
                    login, blockchainName, block.blockNumber);
            return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "bad_signature", serverLastNum, serverLastHashHex);
        }

        // 7) line columns + strict continuity check.
        Integer lineCode = null;
        Integer prevLineNumber = null;
        byte[] prevLineHash32 = null;
        Integer thisLineNumber = null;

        if (block.body instanceof BodyHasLine bl) {
            lineCode = bl.lineCode();
            prevLineNumber = bl.prevLineBlockGlobalNumber();
            prevLineHash32 = bl.prevLineBlockHash32();

            try {
                LineContinuity.Result lineResult = validateLineContinuity(blockchainName, block, bl);
                String lineError = lineResult.error();
                if (lineError != null) {
                    log.warn("AddBlock: {} (login={}, blockchainName={}, blockNumber={}, lineCode={}, prevLineNumber={}, lineSeq={})",
                            lineError, login, blockchainName, block.blockNumber, lineCode, prevLineNumber, bl.lineSeq());
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, lineError, serverLastNum, serverLastHashHex);
                }
                thisLineNumber = lineResult.sequence();
            } catch (Exception e) {
                log.error("AddBlock: db_error_line_check (login={}, blockchainName={}, blockNumber={})",
                        login, blockchainName, block.blockNumber, e);
                return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "db_error_line_check", serverLastNum, serverLastHashHex);
            }
        }

        // 8) сформировать запись и атомарно записать в PostgreSQL вместе с новым state
        try {
            BlockEntry be = new BlockEntry();
            be.setLogin(login);
            be.setForkNumber(java.util.Objects.requireNonNull(BlockchainNameUtil.forkNumberFromBlockchainName(blockchainName), "invalid blockchainName fork"));

            be.setBlockNumber(block.blockNumber);
            be.setMsgType(block.type & 0xFFFF);
            be.setMsgSubType(block.subType & 0xFFFF);

            be.setBlockBytes(block.toBytes());
            be.setBlockHash(block.getHash32());
            be.setBlockSignature(block.getSignature64());
            be.setDataItemId(block.getDataItemId32());
            be.setArweavePublishPending(publishToArweave);

            // line columns (optional)
            be.setLineCode(lineCode);
            be.setPrevLineNumber(prevLineNumber);
            be.setPrevLineHash(prevLineHash32);
            be.setThisLineNumber(thisLineNumber);

            // target columns (optional). Signed identity is login + blockNumber + blockHash.
            // toForkNumber is historical metadata only and never participates in target identity.
            if (block.body instanceof BodyHasTarget t) {
                int type = block.type & 0xFFFF;
                int sub = block.subType & 0xFFFF;
                boolean isTextEdit = type == 1
                        && (sub == (MsgSubType.TEXT_EDIT_POST & 0xFFFF) || sub == (MsgSubType.TEXT_EDIT_REPLY & 0xFFFF));

                String targetLogin = t.toLogin();
                Integer targetForkNumber = t.toForkNumber();
                if (isTextEdit) {
                    // EDIT target is compact and belongs to this logical user history; physical fork is resolved canonically.
                    targetLogin = login;
                    targetForkNumber = null;
                }

                be.setToLogin(targetLogin);
                be.setToForkNumber(targetForkNumber);
                be.setToBlockNumber(t.toBlockGlobalNumber());
                be.setToBlockHash(t.toBlockHashBytes());
            }

            // edit helper (optional): TEXT_EDIT_* targets are resolved against logical canonical history
            int type = block.type & 0xFFFF;
            int sub = block.subType & 0xFFFF;

            if (type == 1
                    && (sub == (MsgSubType.TEXT_EDIT_POST & 0xFFFF) || sub == (MsgSubType.TEXT_EDIT_REPLY & 0xFFFF))
                    && be.getToBlockNumber() != null) {
                be.setEditedByBlockNumber(be.getToBlockNumber());
            }

            // Архивные блоки уже подписаны; их допустимость для текущего рейтинга
            // определяет проекция, а не порядок восстановления разных пользователей.
            if (publishToArweave && block.body instanceof ConnectionBody connectionBody) {
                String votingError = validateConnectionVotingRights(login, block.subType & 0xFFFF, connectionBody.toLogin());
                if (votingError != null) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, votingError, serverLastNum, serverLastHashHex);
                }
            }

            UserParamEntry upsertedParam = null;
            if (block.body instanceof UserParamBody upBody) {
                if (publishToArweave && "shine".equalsIgnoreCase(upBody.paramKey.strip())) {
                    try (Connection c = shine.db.DbController.getInstance().getConnection();
                         PreparedStatement ps = c.prepareStatement("SELECT shine_can_declare_shine(?)")) {
                        ps.setString(1, login);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next() || !rs.getBoolean(1)) return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "shine_declaration_not_allowed", serverLastNum, serverLastHashHex);
                        }
                    }
                }
                if (publishToArweave && ("account_role".equalsIgnoreCase(upBody.paramKey.strip())
                        || "official".equalsIgnoreCase(upBody.paramKey.strip()))) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "account_type_immutable", serverLastNum, serverLastHashHex);
                }
                if (publishToArweave && "gender".equalsIgnoreCase(upBody.paramKey.strip())) {
                    return new AddBlockResult(WireCodes.Status.BAD_REQUEST, "gender_disabled", serverLastNum, serverLastHashHex);
                }
                String effectiveLogin = (st.getLogin() != null && !st.getLogin().isBlank())
                        ? st.getLogin()
                        : login;
                if (!"gender".equalsIgnoreCase(upBody.paramKey.strip())) upsertedParam = new UserParamEntry(
                        effectiveLogin,
                        upBody.paramKey,
                        block.timestamp * 1000L,
                        upBody.paramValue,
                        null,
                        null
                );
            }

            UserNotificationEntry notificationEntry = buildNotificationEntry(block, be);
            List<String> counterChangedLogins = dbWriter.appendBlockAndState(
                    blockchainName, block, st, be, upsertedParam, channelNameStateEntry, channelMetaUpdateEntry, notificationEntry, replayMode);

            if (!replayMode) {
                for (String changedLogin : counterChangedLogins) {
                    UserCountersSupport.pushChanged(changedLogin);
                }
            }

            // Chat200 is legacy/non-working/unused.  Do not create or mutate Chat200 projections.
            // The historical helper code remains below only for archive compatibility and may be removed later.

            // Пользовательский DataItem публикует клиент; сервер сохраняет исходную пару.
        } catch (Exception e) {
            if (isChannelSlugConflict(e)) {
                return new AddBlockResult(409, "channel_name_already_exists", serverLastNum, serverLastHashHex);
            }
            log.error("AddBlock: внутренняя ошибка при записи блока (login={}, blockchainName={}, blockNumber={})",
                    login, blockchainName, block.blockNumber, e);
            return new AddBlockResult(WireCodes.Status.INTERNAL_ERROR, "internal_error", serverLastNum, serverLastHashHex);
        }

        String newHashHex = toHex(block.getHash32());

        log.info("✅ AddBlock ok: login={}, blockchainName={}, blockNumber={}, newHash={}",
                login, blockchainName, block.blockNumber, newHashHex);

        // Legacy server-to-server replication is intentionally disabled.
        // Arweave/Turbo is the supported cross-server recovery/synchronization source.

        return new AddBlockResult(WireCodes.Status.OK, null, block.blockNumber, newHashHex);
    }

    /**
     * Архивный импорт использует ту же проверку и запись, что обычный AddBlock,
     * но не запускает повторную межсерверную репликацию уже импортированного блока.
     */
    public ArweaveImportResult addBlockFromArweave(String blockchainName, byte[] rawBlockBytes) {
        return addBlockFromStoredBytes(blockchainName, rawBlockBytes, false);
    }

    /** Deterministic local replay: rebuild SQL projections without live notifications/unread/push side effects. */
    public ArweaveImportResult addBlockFromReplay(String blockchainName, byte[] rawBlockBytes) {
        return addBlockFromStoredBytes(blockchainName, rawBlockBytes, true);
    }

    private ArweaveImportResult addBlockFromStoredBytes(String blockchainName, byte[] rawBlockBytes, boolean replayMode) {
        if (BlockchainNameUtil.forkNumberFromBlockchainName(blockchainName) == null)
            return new ArweaveImportResult(false, "bad_blockchain_name", -1, "");
        if (!replayMode && BlockchainResyncGuard.isBlockedForExternalAddBlock(blockchainName)) {
            return new ArweaveImportResult(false, "chain_resync_in_progress", -1, "");
        }
        if (rawBlockBytes == null || rawBlockBytes.length == 0) {
            return new ArweaveImportResult(false, "empty_block", -1, "");
        }
        final BchBlockEntry parsed;
        try {
            parsed = BchBlockEntry.fromCoreContent(rawBlockBytes);
        } catch (Exception e) {
            return new ArweaveImportResult(false, "bad_block_format", -1, "");
        }
        ReentrantLock lock = BlockchainLocks.lockFor(blockchainName);
        lock.lock();
        try {
            // Повтор импорта должен относиться именно к выбранной канонической цепочке.
            // Наличие того же ID в произвольной ветке не означает успешный импорт сюда.
            try {
                BlockEntry existing = canonicalChain.getBlock(blockchainName, parsed.blockNumber);
                if (existing != null && Arrays.equals(existing.getDataItemId(), parsed.getDataItemId32())
                        && Arrays.equals(existing.getBlockBytes(), rawBlockBytes)) {
                    return new ArweaveImportResult(true, "already_present", parsed.blockNumber, toHex(parsed.getHash32()));
                }
            } catch (SQLException e) {
                return new ArweaveImportResult(false, "db_error", -1, "");
            }
            AddBlockResult r = addBlock(
                    blockchainName,
                    parsed.blockNumber,
                    toHex(parsed.prevHash32),
                    Base64Ws.encode(rawBlockBytes),
                    false,
                    false,
                    replayMode
            );
            return new ArweaveImportResult(r.isOk(), r.reasonCode, r.serverLastBlockNumber, r.serverLastBlockHashHex);
        } finally {
            lock.unlock();
        }
    }

    public record ArweaveImportResult(boolean ok, String reasonCode, int serverLastBlockNumber, String serverLastBlockHashHex) {}

    /* ===================================================================== */
    /* ====================== Helpers ====================================== */
    /* ===================================================================== */

    /**
     * Проверяет не просто существование prev-блока, а именно продолжение текущего хвоста линии.
     * Это запрещает боковые ветки линии и гарантирует монотонный sequence.
     */
    private LineContinuity.Result validateLineContinuity(String blockchainName, BchBlockEntry block, BodyHasLine line) throws Exception {
        int type = block.type & 0xffff;
        int lineCode = line.lineCode();
        int rootBlockNumber;
        int firstSequence;

        if (block.body instanceof UserParamBody || block.body instanceof ConnectionBody) {
            if (lineCode != 0) return LineContinuity.Result.rejected("bad_line_code");
            rootBlockNumber = 0;
            firstSequence = 1;
        } else if (block.body instanceof CreateChannelBody || block.body instanceof ForkBody) {
            if (lineCode != 0) return LineContinuity.Result.rejected("bad_line_code");
            rootBlockNumber = 0;
            firstSequence = 1;
        } else if (block.body instanceof TextLineBody) {
            if (lineCode < 0) return LineContinuity.Result.rejected("bad_line_code");
            rootBlockNumber = lineCode;
            // Channel sequence is zero-based after its root anchor.
            firstSequence = 0;
        } else {
            return LineContinuity.Result.rejected("unsupported_line_body");
        }

        BlockEntry root = canonicalChain.getBlock(blockchainName, rootBlockNumber);
        if (root == null) return LineContinuity.Result.rejected("line_root_not_found");
        if (rootBlockNumber == 0) {
            try {
                if (!(BchBlockEntry.fromCoreContent(root.getBlockBytes()).body instanceof HeaderBody)) return LineContinuity.Result.rejected("bad_line_root");
            } catch (Exception e) {
                return LineContinuity.Result.rejected("bad_line_root");
            }
        } else {
            try {
                if (!(BchBlockEntry.fromCoreContent(root.getBlockBytes()).body instanceof CreateChannelBody)) return LineContinuity.Result.rejected("bad_line_root");
            } catch (Exception e) {
                return LineContinuity.Result.rejected("bad_line_root");
            }
        }

        BlockEntry tail;
        try (Connection resolverConnection = shine.db.DbController.getInstance().getConnection()) {
            tail = canonicalChain.getLastLineBlock(resolverConnection, blockchainName, type, lineCode, block.blockNumber);
        }
        return LineContinuity.resolve(line, rootBlockNumber, firstSequence, root, tail);
    }

    private String validateConnectionVotingRights(String actorLogin, int subType, String targetLogin) {
        boolean personal = switch (subType) { case 10,14,40,50,52,54,60 -> true; default -> false; };
        if (!personal && subType != (MsgSubType.CONNECTION_OFFICIAL_ACCOUNT_CONFIRMED & 0xFFFF)
                && subType != (MsgSubType.CONNECTION_SHINE_CONFIRMED & 0xFFFF)) return null;
        if (targetLogin == null || targetLogin.isBlank() || targetLogin.equalsIgnoreCase(actorLogin))
            return "bad_connection_target";
        boolean primary = subType == (MsgSubType.CONNECTION_OFFICIAL_ACCOUNT_CONFIRMED & 0xFFFF);
        String sql = personal ? "SELECT shine_can_personal_relation(?,?,?)" : primary
                ? "SELECT shine_can_confirm_primary(?,?)"
                : "SELECT shine_can_confirm_shine(?,?)";
        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, actorLogin); ps.setString(2, targetLogin);
            if (personal) ps.setInt(3, subType);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !rs.getBoolean(1)) return personal ? "personal_relation_not_allowed" : primary ? "primary_vote_not_allowed" : "shine_vote_not_allowed";
            }
            return null;
        } catch (Exception e) {
            log.warn("Connection voting permission check failed actor={} target={} subtype={}", actorLogin, targetLogin, subType, e);
            return "voting_permission_check_failed";
        }
    }

    private static byte[] decodeBase64(String b64) {
        if (b64 == null) throw new IllegalArgumentException("blockBytesB64 == null");
        String value = b64.trim();
        long maxEncoded = 4L * ((CoreContentContainer.MAX_CONTAINER_BYTES + 2L) / 3L);
        if (value.length() > maxEncoded) throw new IllegalArgumentException("blockBytesB64 too large");
        byte[] decoded = Base64Ws.decode(value);
        if (decoded.length > CoreContentContainer.MAX_CONTAINER_BYTES)
            throw new IllegalArgumentException("CORE/CONTENT container too large");
        return decoded;
    }

    private static boolean isChannelSlugConflict(Throwable throwable) {
        Throwable cur = throwable;
        while (cur != null) {
            String message = String.valueOf(cur.getMessage());
            if (message.contains("uq_channel_names_state_owner_type_slug")
                    || message.contains("channel_names_state.owner_bch_name")
                    || message.contains("channel_names_state.slug")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /** @deprecated Chat200 is legacy/non-working/unused. */
    @Deprecated
    private static final class Chat200CreateSeed {
        String ownerLogin;
        String ownerBch;
        int rootBlockNumber;
        byte[] rootBlockHash;
        String channelName;
        int channelTypeVersion;
        String chatTitle;
        long updatedAtMs;
    }

    private static final class ExistingChannelState {
        String slug;
    }

    private String validateEditPostTarget(String ownerBch, BchBlockEntry block) throws Exception {
        if (!(block.body instanceof TextLineBody editBody)) return "bad_block_body";
        Integer targetBlockNumber = editBody.toBlockGlobalNumber();
        byte[] targetHash = editBody.toBlockHashBytes();
        if (targetBlockNumber == null || targetHash == null || targetHash.length != 32) return "bad_block_body";

        BlockEntry target = canonicalChain.getBlock(ownerBch, targetBlockNumber);
        if (target == null || target.getBlockHash() == null || !Arrays.equals(target.getBlockHash(), targetHash)) {
            return "edit_target_not_found";
        }
        if (target.getMsgType() != 1 || target.getMsgSubType() != (MsgSubType.TEXT_POST & 0xFFFF)) {
            return "edit_post_target_must_be_text_post";
        }
        return null;
    }

    private String validateEditReplyTarget(String ownerBch, BchBlockEntry block) throws Exception {
        if (!(block.body instanceof TextReplyBody editBody)) return "bad_block_body";
        Integer targetBlockNumber = editBody.toBlockGlobalNumber();
        byte[] targetHash = editBody.toBlockHashBytes();
        if (targetBlockNumber == null || targetHash == null || targetHash.length != 32) return "bad_block_body";

        BlockEntry target = canonicalChain.getBlock(ownerBch, targetBlockNumber);
        if (target == null || target.getBlockHash() == null || !Arrays.equals(target.getBlockHash(), targetHash)) {
            return "edit_target_not_found";
        }
        if (target.getMsgType() != 1 || target.getMsgSubType() != (MsgSubType.TEXT_REPLY & 0xFFFF)) {
            return "edit_reply_target_must_be_text_reply";
        }
        return null;
    }

    private String validateStatusActionTarget(BchBlockEntry block) throws Exception {
        if (!(block.body instanceof StatusActionBody statusBody)) return "bad_block_body";
        String targetLogin = statusBody.toLogin();
        Integer targetFork = statusBody.toForkNumber();
        Integer targetBlockNumber = statusBody.toBlockGlobalNumber();
        byte[] targetHash = statusBody.toBlockHashBytes();
        if (targetLogin == null || targetLogin.isBlank() || targetFork == null
                || targetBlockNumber == null || targetHash == null || targetHash.length != 32) {
            return "bad_block_body";
        }

        // forkNumber is historical only. It is used here solely as a physical lookup hint.
        if (targetFork <= 0) return null;
        String targetBch = BlockchainNameUtil.blockchainName(targetLogin, targetFork);
        BlockEntry target = blocksDAO.getByNumber(targetBch, targetBlockNumber);
        if (target == null || target.getBlockHash() == null || !Arrays.equals(target.getBlockHash(), targetHash)) {
            return null;
        }
        int statusSubType = block.subType & 0xFFFF;
        if (statusSubType == (MsgSubType.STATUS_CONFIRMED & 0xFFFF)) {
            return target.getMsgType() == 5 ? null : "status_confirmed_target_must_be_status_action";
        }
        if (target.getMsgType() != 1) return "status_action_target_not_allowed";

        int targetSubType = target.getMsgSubType();
        if (statusSubType == (MsgSubType.STATUS_DONE_ONCE & 0xFFFF)
                || statusSubType == (MsgSubType.STATUS_LEARNED & 0xFFFF)) {
            return targetSubType == (MsgSubType.TEXT_EXERCISE & 0xFFFF) ? null : "status_action_target_not_allowed";
        }
        if (statusSubType == (MsgSubType.STATUS_SERVICE_PASSED & 0xFFFF)) {
            return targetSubType == (MsgSubType.TEXT_SERVICE & 0xFFFF) ? null : "status_action_target_not_allowed";
        }
        if (statusSubType == (MsgSubType.STATUS_INTERESTED & 0xFFFF)
                || statusSubType == (MsgSubType.STATUS_STARTED & 0xFFFF)
                || statusSubType == (MsgSubType.STATUS_IN_STUDY & 0xFFFF)
                || statusSubType == (MsgSubType.STATUS_ABANDONED & 0xFFFF)
                || statusSubType == (MsgSubType.STATUS_COMPLETED & 0xFFFF)) {
            return targetSubType == (MsgSubType.TEXT_COURSE & 0xFFFF) ? null : "status_action_target_not_allowed";
        }
        return "status_action_target_not_allowed";
    }

    private ExistingChannelState loadExistingChannelState(String ownerBch, int rootBlockNumber) throws Exception {
        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 SELECT slug
                 FROM channel_names_state
                 WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
                 LIMIT 1
                 """)) {
            ps.setString(1, BlockchainNameUtil.loginFromBlockchainName(ownerBch));
            ps.setInt(2, rootBlockNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                ExistingChannelState state = new ExistingChannelState();
                state.slug = rs.getString("slug");
                return state;
            }
        }
    }

    /** @deprecated Chat200 is legacy/non-working/unused. */
    @Deprecated
    private void upsertChat200StateFromCreate(Chat200CreateSeed seed) throws Exception {
        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 INSERT INTO chat200_state (
                    owner_login, owner_bch_name, channel_root_block_number, channel_root_block_hash,
                    channel_name, channel_type_version, chat_title, updated_at_ms
                 ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                 ON CONFLICT(owner_bch_name, channel_root_block_number) DO UPDATE SET
                    owner_login = excluded.owner_login,
                    channel_root_block_hash = excluded.channel_root_block_hash,
                    channel_name = excluded.channel_name,
                    channel_type_version = excluded.channel_type_version,
                    chat_title = excluded.chat_title,
                    updated_at_ms = excluded.updated_at_ms
                 """)) {
            ps.setString(1, seed.ownerLogin);
            ps.setString(2, seed.ownerBch);
            ps.setInt(3, seed.rootBlockNumber);
            ps.setBytes(4, seed.rootBlockHash);
            ps.setString(5, seed.channelName);
            ps.setInt(6, seed.channelTypeVersion);
            ps.setString(7, seed.chatTitle == null ? "" : seed.chatTitle);
            ps.setLong(8, seed.updatedAtMs);
            ps.executeUpdate();
        }
    }

    /** @deprecated Chat200 is legacy/non-working/unused. */
    @Deprecated
    private void maybeApplyChat200Command(String ownerBch, BchBlockEntry block) throws Exception {
        int msgType = block.type & 0xFFFF;
        int msgSubType = block.subType & 0xFFFF;
        if (msgType != 1 || msgSubType != (MsgSubType.TEXT_POST & 0xFFFF)) return;
        if (!(block.body instanceof TextLineBody tlb)) return;

        Integer lineCode = tlb.lineCode();
        if (lineCode == null || lineCode <= 0) return;

        if (!isChat200Channel(ownerBch, lineCode)) return;
        BlockEntry rootPhysical = canonicalChain.getBlock(ownerBch, lineCode);
        String chatOwnerBch = rootPhysical == null ? ownerBch : rootPhysical.getBchName();

        CommandParsed cmd = parseChatCommand(tlb.message);
        if (cmd == null) return;

        long updatedAtMs = block.timestamp * 1000L;
        if ("desc".equals(cmd.command)) {
            try (Connection c = shine.db.DbController.getInstance().getConnection();
                 PreparedStatement ps = c.prepareStatement("""
                    UPDATE chat200_state
                    SET chat_title = ?, updated_at_ms = ?
                    WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
                    """)) {
                ps.setString(1, cmd.arg1 == null ? "" : cmd.arg1);
                ps.setLong(2, updatedAtMs);
                ps.setString(3, chatOwnerBch);
                ps.setInt(4, lineCode);
                ps.executeUpdate();
            }
            return;
        }

        if (!("add".equals(cmd.command) || "remove".equals(cmd.command))) return;
        String memberLogin = cmd.arg1 == null ? "" : cmd.arg1.trim();
        String memberChannel = cmd.arg2 == null ? "" : cmd.arg2.trim();
        if (memberLogin.isBlank() || memberChannel.isBlank()) return;

        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 INSERT INTO chat200_members_state (
                    owner_bch_name, channel_root_block_number, member_login, member_channel_name,
                    is_active, updated_at_ms, updated_by_block_number
                 ) VALUES (?, ?, ?, ?, ?, ?, ?)
                 ON CONFLICT(owner_bch_name, channel_root_block_number, member_login, member_channel_name)
                 DO UPDATE SET
                    is_active = excluded.is_active,
                    updated_at_ms = excluded.updated_at_ms,
                    updated_by_block_number = excluded.updated_by_block_number
                 """)) {
            ps.setString(1, chatOwnerBch);
            ps.setInt(2, lineCode);
            ps.setString(3, memberLogin);
            ps.setString(4, memberChannel);
            ps.setInt(5, "add".equals(cmd.command) ? 1 : 0);
            ps.setLong(6, updatedAtMs);
            ps.setInt(7, block.blockNumber);
            ps.executeUpdate();
        }
    }

    /** @deprecated Chat200 is legacy/non-working/unused. */
    @Deprecated
    private boolean isChat200Channel(String ownerBch, int rootBlockNumber) throws Exception {
        try (Connection c = shine.db.DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 SELECT channel_type_code
                 FROM channel_names_state
                 WHERE LOWER(owner_login)=LOWER(?) AND channel_root_block_number = ?
                 LIMIT 1
                 """)) {
            ps.setString(1, BlockchainNameUtil.loginFromBlockchainName(ownerBch));
            ps.setInt(2, rootBlockNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                return rs.getInt("channel_type_code") == (CreateChannelBody.CHANNEL_TYPE_GROUP & 0xFFFF);
            }
        }
    }

    private static final class CommandParsed {
        final String command;
        final String arg1;
        final String arg2;
        private CommandParsed(String command, String arg1, String arg2) {
            this.command = command;
            this.arg1 = arg1;
            this.arg2 = arg2;
        }
    }

    private static CommandParsed parseChatCommand(String text) {
        String value = String.valueOf(text == null ? "" : text).trim();
        if (!value.startsWith("/.")) return null;
        String raw = value.substring(2).trim();
        if (raw.isBlank()) return null;
        int sp = raw.indexOf(' ');
        String cmd = (sp < 0 ? raw : raw.substring(0, sp)).trim().toLowerCase();
        String tail = sp < 0 ? "" : raw.substring(sp + 1).trim();
        if ("desc".equals(cmd)) return new CommandParsed("desc", tail, "");
        if ("add".equals(cmd) || "remove".equals(cmd)) {
            String[] parts = tail.split("\\s+", 2);
            String a1 = parts.length > 0 ? parts[0] : "";
            String a2 = parts.length > 1 ? parts[1] : "";
            return new CommandParsed(cmd, a1, a2);
        }
        return null;
    }

    private static long safeAdd(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) throw new ArithmeticException("long overflow");
        return r;
    }

    private static byte[] require32OrThrow(byte[] b, String msg) {
        if (b == null || b.length != 32) throw new IllegalArgumentException(msg);
        return b;
    }

    private UserNotificationEntry buildNotificationEntry(BchBlockEntry block, BlockEntry storedEntry) {
        if (block == null || storedEntry == null) return null;
        if (storedEntry.getToLogin() == null || storedEntry.getToLogin().isBlank()) return null;

        int msgType = block.type & 0xFFFF;
        int msgSubType = block.subType & 0xFFFF;
        long createdAtMs = block.timestamp * 1000L;
        String ownerLogin = storedEntry.getToLogin();
        String sourceLogin = storedEntry.getLogin();

        // A user must never receive a notification for replying to their own message/thread.
        if (ownerLogin.equalsIgnoreCase(sourceLogin)) return null;

        if (msgType == 1
                && msgSubType == (MsgSubType.TEXT_REPLY & 0xFFFF)
                && block.body instanceof TextReplyBody replyBody) {
            UserNotificationEntry entry = baseNotificationEntry(storedEntry, ownerLogin, createdAtMs, msgSubType);
            entry.setNotificationKind("reply");
            entry.setSourceText(replyBody.message == null ? "" : replyBody.message);
            return entry;
        }

        if (msgType == 3 && block.body instanceof ConnectionBody) {
            boolean personalConnection = msgSubType == (MsgSubType.CONNECTION_CLOSE_FRIEND & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_UNCLOSE_FRIEND & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_FRIEND & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_UNFRIEND & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_PARENT & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_CHILD & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_SIBLING & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_SHINE_CONFIRMED & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_SHINE_UNCONFIRMED & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_OFFICIAL_ACCOUNT_CONFIRMED & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_OFFICIAL_ACCOUNT_UNCONFIRMED & 0xFFFF);
            boolean channelEvent = msgSubType == (MsgSubType.CONNECTION_FOLLOW & 0xFFFF)
                    || msgSubType == (MsgSubType.CONNECTION_UNFOLLOW & 0xFFFF);
            if (personalConnection || channelEvent) {
                UserNotificationEntry entry = baseNotificationEntry(storedEntry, ownerLogin, createdAtMs, msgSubType);
                entry.setNotificationKind(channelEvent ? "event" : "connection");
                entry.setSourceText("");
                return entry;
            }
        }

        return null;
    }

    private UserNotificationEntry baseNotificationEntry(BlockEntry storedEntry,
                                                        String ownerLogin,
                                                        long createdAtMs,
                                                        int msgSubType) {
        UserNotificationEntry entry = new UserNotificationEntry();
        entry.setOwnerLogin(ownerLogin);
        entry.setCreatedAtMs(createdAtMs);
        entry.setSourceLogin(storedEntry.getLogin());
        entry.setSourceBchName(blockchainNameFromEntry(storedEntry));
        entry.setSourceBlockNumber(storedEntry.getBlockNumber());
        entry.setSourceBlockHash(storedEntry.getBlockHash());
        entry.setTargetLogin(storedEntry.getToLogin());
        entry.setTargetBchName(storedEntry.getToBchName());
        entry.setTargetBlockNumber(storedEntry.getToBlockNumber());
        entry.setTargetBlockHash(storedEntry.getToBlockHash());
        entry.setSourceMsgSubType(msgSubType);
        return entry;
    }

    private String blockchainNameFromEntry(BlockEntry entry) {
        return entry == null ? null : entry.getBchName();
    }

    private static String toHex(byte[] bytes) {
        if (bytes == null) return "null";
        char[] HEX = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    /**
     * Спец-ответ ошибки AddBlock: стандартный code/message + поля для ресинка.
     * В wire-формате это окажется внутри payload.
     */
    public static final class AddBlockExceptionResponse extends Net_Exception_Response {
        private Integer serverLastGlobalNumber;
        private String serverLastGlobalHash;
        private Integer missingPublicationBlockNumber;
        private String missingPublicationCoreHash;
        private String publicationStatus;
        private Integer retryAfter;
        public Integer getMissingPublicationBlockNumber() { return missingPublicationBlockNumber; }
        public void setMissingPublicationBlockNumber(Integer v) { missingPublicationBlockNumber = v; }
        public String getMissingPublicationCoreHash() { return missingPublicationCoreHash; }
        public void setMissingPublicationCoreHash(String v) { missingPublicationCoreHash = v; }
        public String getPublicationStatus() { return publicationStatus; }
        public void setPublicationStatus(String v) { publicationStatus = v; }
        public Integer getRetryAfter() { return retryAfter; }
        public void setRetryAfter(Integer v) { retryAfter = v; }

        public Integer getServerLastGlobalNumber() {
            return serverLastGlobalNumber;
        }

        public void setServerLastGlobalNumber(Integer serverLastGlobalNumber) {
            this.serverLastGlobalNumber = serverLastGlobalNumber;
        }

        public String getServerLastGlobalHash() {
            return serverLastGlobalHash;
        }

        public void setServerLastGlobalHash(String serverLastGlobalHash) {
            this.serverLastGlobalHash = serverLastGlobalHash;
        }
    }

    private static final class AddBlockResult {
        final int httpStatus;
        final String reasonCode;
        final int serverLastBlockNumber;
        final String serverLastBlockHashHex;
        final int acceptedBlockNumber;
        final boolean alreadyPresent;

        AddBlockResult(int httpStatus, String reasonCode, int serverLastBlockNumber, String serverLastBlockHashHex) {
            this(httpStatus, reasonCode, serverLastBlockNumber, serverLastBlockHashHex, serverLastBlockNumber, false);
        }

        AddBlockResult(int httpStatus, String reasonCode, int serverLastBlockNumber, String serverLastBlockHashHex,
                       int acceptedBlockNumber, boolean alreadyPresent) {
            this.httpStatus = httpStatus;
            this.reasonCode = reasonCode;
            this.serverLastBlockNumber = serverLastBlockNumber;
            this.serverLastBlockHashHex = serverLastBlockHashHex;
            this.acceptedBlockNumber = acceptedBlockNumber;
            this.alreadyPresent = alreadyPresent;
        }

        boolean isOk() { return httpStatus == WireCodes.Status.OK; }
    }
}
