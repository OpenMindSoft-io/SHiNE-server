package server.logic.ws_protocol.JSON.handlers.blockchain;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_BlockPublication_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_BlockPublication_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import shine.db.dao.BlockPublicationsDAO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Очередь публикации и уведомление о результате загрузки клиентом. */
public final class Net_BlockPublication_Handler implements JsonMessageHandler {
    private final BlockPublicationsDAO dao = BlockPublicationsDAO.getInstance();

    @Override public Net_Response handle(Net_Request base, ConnectionContext ctx) {
        Net_BlockPublication_Request req = (Net_BlockPublication_Request) base;
        String chain = req.getBlockchainName();
        if (ctx == null || !ctx.isAuthenticatedUser() || ctx.getCurrentUser() == null
                || chain == null || !chain.equals(ctx.getCurrentUser().getBlockchainName())) {
            return NetExceptionResponseFactory.error(req, 403, "FORBIDDEN", "Недоступная цепочка");
        }
        int dash = chain.lastIndexOf('-');
        if (dash < 0) return NetExceptionResponseFactory.error(req, 400, "BAD_CHAIN", "Некорректная цепочка");
        String login = chain.substring(0, dash);
        int fork;
        try { fork = Integer.parseInt(chain.substring(dash + 1)); }
        catch (NumberFormatException e) { return NetExceptionResponseFactory.error(req, 400, "BAD_CHAIN", "Некорректная цепочка"); }
        try {
            Net_BlockPublication_Response response = new Net_BlockPublication_Response();
            response.setOp(req.getOp()); response.setRequestId(req.getRequestId()); response.setStatus(200);
            if ("report".equals(req.getAction())) {
                BlockPublicationsDAO.Row r = dao.get(login, fork, req.getBlockNumber());
                if (r == null) return NetExceptionResponseFactory.error(req, 404, "BLOCK_NOT_FOUND", "Блок не найден");
                if (!r.coreId().equals(req.getCoreId()) || !r.contentId().equals(req.getContentId())
                        || !HexFormat.of().formatHex(r.coreHash()).equalsIgnoreCase(req.getCoreHash())
                        || !HexFormat.of().formatHex(r.contentHash()).equalsIgnoreCase(req.getContentHash())) {
                    return NetExceptionResponseFactory.error(req, 409, "PUBLICATION_CONFLICT", "Другая подписанная пара");
                }
                dao.clientReported(r, req.getError() == null ? null : req.getError().substring(0, Math.min(500, req.getError().length())), System.currentTimeMillis());
                response.setPublicationStatus("TURBO_CONFIRMED".equals(r.status()) || "ARWEAVE_CONFIRMED".equals(r.status())
                        ? r.status() : req.getError() == null || req.getError().isBlank() ? "TURBO_SUBMITTED" : "FAILED_RETRYABLE");
                return response;
            }
            if (!"list".equals(req.getAction())) return NetExceptionResponseFactory.error(req, 400, "BAD_ACTION", "Некорректное действие");
            List<Map<String,Object>> out = new ArrayList<>();
            for (BlockPublicationsDAO.Row r : dao.pending(login, fork, 16)) {
                out.add(Map.of("blockNumber", r.number(),
                        "coreId", r.coreId(), "contentId", r.contentId(),
                        "coreHash", HexFormat.of().formatHex(r.coreHash()), "contentHash", HexFormat.of().formatHex(r.contentHash()),
                        "publicationStatus", r.status(), "contentConfirmed", r.contentConfirmed(), "coreConfirmed", r.coreConfirmed(),
                        "firstReceivedAt", r.receivedAt()));
            }
            response.setPendingBlocks(out);
            return response;
        } catch (Exception e) {
            return NetExceptionResponseFactory.error(req, 500, "PUBLICATION_DB_ERROR", "Не удалось прочитать публикации");
        }
    }
}
