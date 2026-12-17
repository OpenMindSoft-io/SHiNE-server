package server.logic.ws_protocol.JSON.messages;

import shine.db.entities.SignedMessageEntry;

public final class DmDeliveryIds {
    private DmDeliveryIds() {}

    public static String forEntry(SignedMessageEntry entry) {
        if (entry == null) throw new IllegalArgumentException("EMPTY_MESSAGE");
        return entry.getMessageKey() + ":" + entry.getRevisionTimeMs() + ":" + entry.getReencryptedAtMs();
    }
}
