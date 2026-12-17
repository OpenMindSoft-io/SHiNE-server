package server.logic.ws_protocol.JSON.handlers.connections;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_ListContacts_Request;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_ListContacts_Response;
import server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.DmDialogStateDAO;
import shine.db.dao.UserProfileStateDAO;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

public class Net_ListContacts_Handler implements JsonMessageHandler {
    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_ListContacts_Request req = (Net_ListContacts_Request) baseRequest;
        if (ctx == null || !ctx.isAuthenticatedUser()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.UNVERIFIED, "NOT_AUTHENTICATED", "Требуется авторизация");
        }

        try (Connection c = shine.db.DbController.getInstance().getConnection()) {
            List<DmDialogStateDAO.DialogSummary> dialogs = DmDialogStateDAO.getInstance().listInboxDialogs(c, ctx.getLogin());
            Net_ListContacts_Response resp = new Net_ListContacts_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(ctx.getLogin());
            resp.setDialogs(toDialogItems(c, dialogs));
            return resp;
        }
    }

    private List<Net_ListContacts_Response.DialogItem> toDialogItems(Connection c, List<DmDialogStateDAO.DialogSummary> dialogs) throws Exception {
        List<Net_ListContacts_Response.DialogItem> items = new ArrayList<>();
        if (dialogs == null) return items;
        for (DmDialogStateDAO.DialogSummary dialog : dialogs) {
            Net_ListContacts_Response.DialogItem item = new Net_ListContacts_Response.DialogItem();
            item.setPeerLogin(dialog.peerLogin());
            item.setRelationFlag(dialog.relationFlag());
            UserProfileStateDAO.ProfileCard card = UserProfileStateDAO.getInstance().get(c, dialog.peerLogin());
            item.setFirstName(card.firstName());
            item.setLastName(card.lastName());
            item.setAvatarAr(card.avatarAr());
            item.setAvatar(parseAvatar(card.avatarAr()));
            item.setAccountRole(card.accountRole());
            item.setShineStatus(card.shineStatus());
            item.setLastMessageBlobB64(dialog.lastMessageBlobB64());
            item.setLastMessageTimeMs(dialog.lastMessageTimeMs());
            item.setUnreadCount(dialog.unreadCount());
            item.setHasDialog(dialog.hasDialog());
            items.add(item);
        }
        return items;
    }
    private static Net_ListContacts_Response.Avatar parseAvatar(String value) {
        Net_ListContacts_Response.Avatar out = new Net_ListContacts_Response.Avatar();
        AvatarValueParser.Parsed parsed = AvatarValueParser.parse(value);
        if (!parsed.ok()) return out;
        out.setAr(parsed.ar());
        out.setPr(parsed.pr());
        return out;
    }


}
