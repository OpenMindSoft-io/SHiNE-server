package server.logic.ws_protocol.JSON.messages;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.push.WsEventSender;
import shine.db.entities.DmDeliveryStateEntry;

public final class DmDeliveryRealtime {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DmDeliveryRealtime() {}

    public static void notifySender(DmDeliveryStateEntry state) {
        if (state == null || state.getFromLogin() == null || state.getFromLogin().isBlank()) return;
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("baseKey", state.getBaseKey());
        payload.put("outgoingKey", state.getOutgoingMessageKey());
        payload.put("deliveryState", state.deliveryStateCode());
        for (ConnectionContext ctx : ActiveConnectionsRegistry.getInstance().getByLogin(state.getFromLogin())) {
            WsEventSender.sendEvent(ctx, "DmDeliveryStateChanged", state.getOutgoingMessageKey(), payload);
        }
    }
}
