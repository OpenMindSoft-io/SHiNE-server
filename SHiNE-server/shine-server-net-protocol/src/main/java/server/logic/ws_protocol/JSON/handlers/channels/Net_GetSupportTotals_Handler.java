package server.logic.ws_protocol.JSON.handlers.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportTotals_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_GetSupportTotals_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import java.sql.*;
import java.util.*;

/**
 * Публичные итоги только после проверки канала, автора и фактических блоков.
 * Сырые идентификаторы из Solana-инструкций НЕ являются доказательством авторства.
 */
public final class Net_GetSupportTotals_Handler implements JsonMessageHandler {
    private static final Logger log = LoggerFactory.getLogger(Net_GetSupportTotals_Handler.class);
    @Override public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) {
        var request = (Net_GetSupportTotals_Request) baseRequest;
        String hash = request.getChannelRootBlockHash();
        Long number = request.getChannelRootBlockNumber();
        if (hash == null || !hash.matches("(?i)[0-9a-f]{64}") || number == null || number < 0 || number > Integer.MAX_VALUE) {
            return NetExceptionResponseFactory.error(request, WireCodes.Status.BAD_REQUEST,
                    "bad_selector", "Некорректный идентификатор канала");
        }
        var response = new Net_GetSupportTotals_Response();
        response.setOp(request.getOp());
        response.setRequestId(request.getRequestId());
        response.setStatus(WireCodes.Status.OK);
        response.setChannelReceivedStarCents("0");
        response.setMessages(List.of());
        try (Connection c = DbController.getInstance().getConnection()) {
            // Канал и автор сообщения проверяются по локальной проекции и исходным блокам.
            String sql = """
                SELECT COALESCE(SUM(a.amount_star_cents),0) AS total
                FROM solana_support_content_totals a
                JOIN channel_names_state cn
                  ON cn.channel_root_block_number = ?
                 AND encode(cn.channel_root_block_hash,'hex') = ?
                 AND a.channel_block_number=cn.channel_root_block_number
                 AND a.channel_block_hash=encode(cn.channel_root_block_hash,'hex')
                WHERE a.target_type IN (1,2)
                """;
            try (PreparedStatement p = c.prepareStatement(sql)) {
                p.setLong(1, number); p.setString(2, hash.toLowerCase(Locale.ROOT));
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) response.setChannelReceivedStarCents(r.getBigDecimal(1).toBigIntegerExact().toString());
                }
            }
            String messagesSql = """
                SELECT a.message_block_number, a.message_block_hash, a.amount_star_cents AS total
                FROM solana_support_content_totals a
                JOIN channel_names_state cn
                  ON cn.channel_root_block_number = ?
                 AND encode(cn.channel_root_block_hash,'hex') = ?
                 AND a.channel_block_number=cn.channel_root_block_number
                 AND a.channel_block_hash=encode(cn.channel_root_block_hash,'hex')
                JOIN blocks b ON b.block_number=a.message_block_number
                  AND encode(b.block_hash,'hex')=a.message_block_hash
                  AND b.bch_name=cn.owner_bch_name
                WHERE a.target_type=2
                ORDER BY total DESC LIMIT 2000
                """;
            List<Net_GetSupportTotals_Response.MessageTotal> items = new ArrayList<>();
            try (PreparedStatement p = c.prepareStatement(messagesSql)) {
                p.setLong(1, number); p.setString(2, hash.toLowerCase(Locale.ROOT));
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) items.add(new Net_GetSupportTotals_Response.MessageTotal(
                            r.getBigDecimal(1).toBigIntegerExact().toString(), r.getString(2),
                            r.getBigDecimal(3).toBigIntegerExact().toString()));
                }
            }
            response.setMessages(items);
            return response;
        } catch (SQLException e) {
            log.error("GetSupportTotals failed", e);
            return NetExceptionResponseFactory.error(request, WireCodes.Status.INTERNAL_ERROR,
                    "support_totals_unavailable", "Статистика поддержки пока недоступна");
        }
    }
}
