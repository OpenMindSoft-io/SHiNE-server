package server.logic.ws_protocol.JSON.handlers.channels;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SearchChannels_Request;
import server.logic.ws_protocol.JSON.handlers.channels.entyties.Net_SearchChannels_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.DbController;
import shine.db.dao.ChannelSearchDAO;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class Net_SearchChannels_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request base, ConnectionContext ctx) {
        Net_SearchChannels_Request req = (Net_SearchChannels_Request) base;
        String query = req.getQuery() == null ? "" : req.getQuery().trim();
        String owner = req.getOwnerLogin() == null ? "" : req.getOwnerLogin().trim();
        if ((query.isEmpty() && owner.isEmpty()) || query.equals("@") || query.startsWith("/")
                || query.startsWith("@/") || query.length() > 120 || owner.length() > 80
                || (req.getLimit() != null && (req.getLimit() < 1 || req.getLimit() > 50))) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST,
                    "BAD_FIELDS", "Нужен query или ownerLogin; limit от 1 до 50; длина query до 120 символов.");
        }
        int limit = req.getLimit() == null ? 10 : req.getLimit();
        try (Connection c = DbController.getInstance().getConnection()) {
            List<Net_SearchChannels_Response.ChannelItem> channels = new ArrayList<>();
            for (var match : ChannelSearchDAO.search(c, query, owner, limit)) {
                var item = new Net_SearchChannels_Response.ChannelItem();
                item.setOwnerLogin(match.ownerLogin()); item.setSlug(match.slug());
                item.setDisplayName(match.displayName()); item.setDescription(match.description());
                item.setAvatarAr(match.avatarAr()); item.setAvatarPr(match.avatarPr());
                item.setOwnerBlockchainName(match.ownerBlockchainName());
                item.setRootBlockNumber(match.rootBlockNumber()); item.setRootBlockHashHex(match.rootBlockHashHex());
                item.setSubscribersCount(match.subscribersCount());
                channels.add(item);
            }
            var resp = new Net_SearchChannels_Response();
            resp.setOp(req.getOp()); resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK); resp.setChannels(channels);
            return resp;
        } catch (SQLException e) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.SERVER_DATA_ERROR,
                    "DB_ERROR", "Ошибка БД при поиске каналов");
        }
    }
}
