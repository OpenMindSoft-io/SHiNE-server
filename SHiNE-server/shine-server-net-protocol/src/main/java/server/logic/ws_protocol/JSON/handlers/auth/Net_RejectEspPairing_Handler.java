package server.logic.ws_protocol.JSON.handlers.auth;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_RejectEspPairing_Request;
import server.logic.ws_protocol.JSON.handlers.auth.entyties.Net_RejectEspPairing_Response;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.dao.EspPairingRequestsDAO;
import shine.db.entities.EspPairingRequestEntry;

public class Net_RejectEspPairing_Handler implements JsonMessageHandler {

    @Override
    public Net_Response handle(Net_Request baseReq, ConnectionContext ctx) throws Exception {
        Net_RejectEspPairing_Request req = (Net_RejectEspPairing_Request) baseReq;
        if (!EspPairingSupport.isTrustedUserSession(ctx)) {
            return NetExceptionResponseFactory.error(
                    req,
                    EspPairingSupport.STATUS_PAIRING_REQUIRES_AUTH_SESSION,
                    "PAIRING_REQUIRES_AUTH_SESSION",
                    "Операция доступна только для авторизованной доверенной сессии пользователя"
            );
        }

        String pairingId = req.getPairingId() == null ? "" : req.getPairingId().trim();
        if (pairingId.isBlank()) {
            return NetExceptionResponseFactory.error(req, WireCodes.Status.BAD_REQUEST, "EMPTY_PAIRING_ID", "Пустой pairingId");
        }
        String reason = EspPairingSupport.normalizeReason(req.getReason());
        if (reason.isBlank()) reason = "rejected_by_homeserver";

        long now = System.currentTimeMillis();
        EspPairingRequestsDAO.getInstance().expirePending(now);
        EspPairingRequestEntry row = EspPairingRequestsDAO.getInstance().getByPairingId(pairingId);
        if (row == null) {
            return NetExceptionResponseFactory.error(req, 404, "PAIRING_NOT_FOUND", "Pairing-заявка не найдена");
        }
        if (!ctx.getLogin().equalsIgnoreCase(row.getLogin())) {
            return NetExceptionResponseFactory.error(req, 422, "PAIRING_OF_ANOTHER_USER", "Нельзя отклонять pairing другого пользователя");
        }
        if (!EspPairingSupport.STATE_CREATED.equals(row.getStatus())) {
            return NetExceptionResponseFactory.error(req, 422, "PAIRING_NOT_PENDING", "Заявка уже не находится в статусе created");
        }

        EspPairingRequestsDAO.getInstance().markRejected(pairingId, reason, ctx.getSessionId(), now);

        Net_RejectEspPairing_Response resp = new Net_RejectEspPairing_Response();
        resp.setOp(req.getOp());
        resp.setRequestId(req.getRequestId());
        resp.setStatus(WireCodes.Status.OK);
        resp.setPairingId(pairingId);
        resp.setState(EspPairingSupport.STATE_REJECTED);
        return resp;
    }
}
