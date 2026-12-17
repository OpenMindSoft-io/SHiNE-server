package server.logic.ws_protocol.JSON.handlers.blockchain;

import blockchain.BchBlockEntry;
import blockchain.body.BodyHasTarget;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetMyBlockchain_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetMyBlockchain_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.BlockchainStateDAO;
import shine.db.dao.CanonicalChainResolver;
import shine.db.dao.CurrentUsersDAO;
import shine.db.entities.BlockEntry;
import shine.db.entities.BlockchainStateEntry;
import shine.db.entities.CurrentUserEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Authenticated, paginated current-chain view used by "Мой блокчейн" and key rotation. */
public final class Net_GetMyBlockchain_Handler implements JsonMessageHandler {
    private final CanonicalChainResolver canonical = CanonicalChainResolver.getInstance();
    private final BlockchainStateDAO states = BlockchainStateDAO.getInstance();
    private final CurrentUsersDAO users = CurrentUsersDAO.getInstance();

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) {
        Net_GetMyBlockchain_Request req = (Net_GetMyBlockchain_Request) baseReq;
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getLogin() == null || ctx.getLogin().isBlank()) {
            return NetExceptionResponseFactory.error(req, 401, "AUTH_REQUIRED", "Нужна авторизованная пользовательская сессия");
        }
        try {
            String login = ctx.getLogin().trim();
            CurrentUserEntry user = users.getByLogin(login);
            if (user == null || user.getBlockchainName() == null || user.getBlockchainName().isBlank()) {
                return NetExceptionResponseFactory.error(req, 404, "BLOCKCHAIN_NOT_FOUND", "Текущий блокчейн пользователя не найден");
            }
            String bch = user.getBlockchainName();
            BlockchainStateEntry state = states.getByBlockchainName(bch);
            int tip = state == null ? -1 : state.getLastBlockNumber();
            String tipHash = state == null ? null : hex(state.getLastBlockHash());
            int limit = req.getLimit() == null ? 50 : Math.max(1, Math.min(100, req.getLimit()));
            int before = req.getBeforeBlock() == null || req.getBeforeBlock() < 0 ? tip : Math.min(tip, req.getBeforeBlock());
            boolean includeBytes = Boolean.TRUE.equals(req.getIncludeBlockBytes());

            List<BlockEntry> rows = new ArrayList<>();
            if (before >= 0) {
                int low = Math.max(0, before - limit + 1);
                for (int n = before; n >= low; n--) {
                    BlockEntry row = canonical.getBlock(bch, n);
                    if (row == null) {
                        return NetExceptionResponseFactory.error(req, 409, "CANONICAL_HISTORY_GAP",
                                "В канонической истории отсутствует блок #" + n);
                    }
                    rows.add(row);
                }
            }
            List<Net_GetMyBlockchain_Response.BlockItem> items = new ArrayList<>(rows.size());
            for (BlockEntry row : rows) {
                BchBlockEntry parsed = BchBlockEntry.fromCoreContent(row.getBlockBytes());
                Net_GetMyBlockchain_Response.BlockItem item = new Net_GetMyBlockchain_Response.BlockItem();
                item.setBlockNumber(row.getBlockNumber());
                item.setBlockHash(hex(row.getBlockHash()));
                item.setPrevBlockHash(hex(parsed.prevHash32));
                item.setTimestampMs(parsed.timestamp * 1000L);
                item.setMsgType(Short.toUnsignedInt(parsed.type));
                item.setMsgSubType(Short.toUnsignedInt(parsed.subType));
                item.setMsgVersion(Short.toUnsignedInt(parsed.version));
                item.setThisLineNumber(row.getThisLineNumber());
                if (parsed.body instanceof BodyHasTarget target) {
                    item.setToLogin(target.toLogin());
                    item.setToForkNumber(target.toForkNumber());
                    item.setToBlockNumber(target.toBlockGlobalNumber());
                    item.setToBlockHash(hex(target.toBlockHashBytes()));
                }
                if (includeBytes) item.setBlockBytesB64(Base64Ws.encode(row.getBlockBytes()));
                items.add(item);
            }

            Net_GetMyBlockchain_Response resp = new Net_GetMyBlockchain_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(login);
            resp.setBlockchainName(bch);
            resp.setTipBlockNumber(tip);
            resp.setTipBlockHash(tipHash);
            resp.setBlocks(items);
            int lowest = rows.isEmpty() ? -1 : rows.get(rows.size() - 1).getBlockNumber();
            resp.setNextBeforeBlock(lowest > 0 ? lowest - 1 : null);
            return resp;
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "GET_MY_BLOCKCHAIN_FAILED", "Не удалось прочитать блокчейн пользователя");
        }
    }

    private static String hex(byte[] bytes) {
        if (bytes == null) return null;
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}
