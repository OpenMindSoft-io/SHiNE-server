package server.logic.ws_protocol.JSON.handlers.system;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ListBlockchainHeads_Request;
import server.logic.ws_protocol.JSON.handlers.system.entyties.Net_ListBlockchainHeads_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.BlockchainStateDAO;
import shine.db.entities.BlockchainStateEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * ListBlockchainHeads — получить краткую сводку по всем blockchain_state.
 * Используется для межсерверной сверки heads перед догоняющей синхронизацией.
 */
public class Net_ListBlockchainHeads_Handler implements JsonMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(Net_ListBlockchainHeads_Handler.class);

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        Net_ListBlockchainHeads_Request req = (Net_ListBlockchainHeads_Request) baseRequest;

        try {
            List<BlockchainStateEntry> states = BlockchainStateDAO.getInstance().listAll();

            Net_ListBlockchainHeads_Response resp = new Net_ListBlockchainHeads_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);

            List<Net_ListBlockchainHeads_Response.Item> items = new ArrayList<>(states.size());
            for (BlockchainStateEntry state : states) {
                Net_ListBlockchainHeads_Response.Item item = new Net_ListBlockchainHeads_Response.Item();
                item.setBlockchainName(state.getBlockchainName());
                item.setLastBlockNumber(state.getLastBlockNumber());
                item.setLastBlockHash(toHex32(state.getLastBlockHash()));
                item.setFileSizeBytes(state.getFileSizeBytes());
                items.add(item);
            }
            resp.setBlockchains(items);

            return resp;
        } catch (Exception e) {
            log.error("❌ Internal error ListBlockchainHeads", e);
            return NetExceptionResponseFactory.error(
                    req,
                    WireCodes.Status.INTERNAL_ERROR,
                    "INTERNAL_ERROR",
                    NetExceptionResponseFactory.detailedMessage("Внутренняя ошибка сервера при ListBlockchainHeads", e)
            );
        }
    }

    private static String toHex32(byte[] bytes32) {
        byte[] b = bytes32;
        if (b == null || b.length != 32) {
            b = new byte[32];
        }
        final char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[64];
        for (int i = 0; i < 32; i++) {
            int v = b[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }
}
