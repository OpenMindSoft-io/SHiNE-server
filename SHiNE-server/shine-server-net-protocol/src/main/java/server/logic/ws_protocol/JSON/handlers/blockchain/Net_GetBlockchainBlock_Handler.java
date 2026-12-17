package server.logic.ws_protocol.JSON.handlers.blockchain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetBlockchainBlock_Request;
import server.logic.ws_protocol.JSON.handlers.blockchain.entyties.Net_GetBlockchainBlock_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.BlocksDAO;
import shine.db.entities.BlockEntry;

/**
 * GetBlockchainBlock — публичное чтение одного конкретного блока по имени цепочки и номеру.
 */
public final class Net_GetBlockchainBlock_Handler implements JsonMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(Net_GetBlockchainBlock_Handler.class);
    private final BlocksDAO blocksDAO = BlocksDAO.getInstance();
    private final shine.db.dao.CanonicalChainResolver canonicalChain = shine.db.dao.CanonicalChainResolver.getInstance();

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_GetBlockchainBlock_Request req = (Net_GetBlockchainBlock_Request) baseRequest;

        String blockchainName = req.getBlockchainName() == null ? "" : req.getBlockchainName().trim();
        if (blockchainName.isEmpty() || req.getBlockNumber() < 0) {
            return NetExceptionResponseFactory.error(
                    req,
                    WireCodes.Status.BAD_REQUEST,
                    "BAD_FIELDS",
                    "Некорректные поля: blockchainName, blockNumber"
            );
        }

        try {
            BlockEntry block = canonicalChain.getBlock(blockchainName, req.getBlockNumber());
            if (block == null || block.getBlockBytes() == null) {
                return NetExceptionResponseFactory.error(
                        req,
                        WireCodes.Status.NOT_FOUND,
                        "BLOCK_NOT_FOUND",
                        "Блок не найден"
                );
            }

            Net_GetBlockchainBlock_Response resp = new Net_GetBlockchainBlock_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setBlockchainName(block.getBchName());
            resp.setBlockNumber(block.getBlockNumber());
            resp.setBlockHash(toHex(block.getBlockHash()));
            resp.setBlockBytesB64(Base64Ws.encode(block.getBlockBytes()));
            return resp;
        } catch (Exception e) {
            log.error("❌ Internal error GetBlockchainBlock blockchainName={} blockNumber={}",
                    blockchainName, req.getBlockNumber(), e);
            return NetExceptionResponseFactory.error(
                    req,
                    WireCodes.Status.INTERNAL_ERROR,
                    "INTERNAL_ERROR",
                    NetExceptionResponseFactory.detailedMessage("Внутренняя ошибка сервера при GetBlockchainBlock", e)
            );
        }
    }

    private static String toHex(byte[] bytes) {
        if (bytes == null) return "";
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
