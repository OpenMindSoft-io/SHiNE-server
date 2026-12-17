package server.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/** Клиент стабильных межсерверных DM-операций. */
public final class RemoteDmSyncClient {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public void sendMessagePair(
            String serverAddressRaw,
            String incomingBlobB64,
            String outgoingBlobB64,
            String sourceServerLogin
    ) throws Exception {
        sendMessagePair(null, serverAddressRaw, incomingBlobB64, outgoingBlobB64, sourceServerLogin);
    }

    public void sendMessagePair(
            String targetServerLogin,
            String serverAddressRaw,
            String incomingBlobB64,
            String outgoingBlobB64,
            String sourceServerLogin
    ) throws Exception {
        String incomingJson = MAPPER.writeValueAsString(incomingBlobB64);
        String outgoingJson = MAPPER.writeValueAsString(outgoingBlobB64);
        String sourceServerLoginJson = toOptionalJsonField("sourceServerLogin", sourceServerLogin);
        JsonNode response = send(targetServerLogin, serverAddressRaw, """
            {
              "op":"ReceiveOutcomingMessage",
              "requestId":%s,
              "payload":{
                "incomingBlobB64":%s,
                "outgoingBlobB64":%s%s
              }
            }
            """.formatted("%s", incomingJson, outgoingJson, sourceServerLoginJson));
        ensureOk("ReceiveOutcomingMessage", response);
    }

    public void receiveIncomingMessage(
            String serverAddressRaw,
            String incomingBlobB64,
            String sourceServerLogin
    ) throws Exception {
        receiveIncomingMessage(null, serverAddressRaw, incomingBlobB64, sourceServerLogin);
    }

    public void receiveIncomingMessage(
            String targetServerLogin,
            String serverAddressRaw,
            String incomingBlobB64,
            String sourceServerLogin
    ) throws Exception {
        String incomingJson = MAPPER.writeValueAsString(incomingBlobB64);
        String sourceServerLoginJson = toOptionalJsonField("sourceServerLogin", sourceServerLogin);
        JsonNode response = send(targetServerLogin, serverAddressRaw, """
            {
              "op":"ReceiveIncomingMessage",
              "requestId":%s,
              "payload":{
                "incomingBlobB64":%s%s
              }
            }
            """.formatted("%s", incomingJson, sourceServerLoginJson));
        ensureOk("ReceiveIncomingMessage", response);
    }

    public RemoteDeliveryStatus getDmDeliveryStatus(String serverAddressRaw, String messageKey) throws Exception {
        return getDmDeliveryStatus(null, serverAddressRaw, messageKey);
    }

    public RemoteDeliveryStatus getDmDeliveryStatus(
            String targetServerLogin, String serverAddressRaw, String messageKey
    ) throws Exception {
        String messageKeyJson = MAPPER.writeValueAsString(messageKey);
        JsonNode response = send(targetServerLogin, serverAddressRaw, """
            {
              "op":"GetDmDeliveryStatus",
              "requestId":%s,
              "payload":{
                "messageKey":%s
              }
            }
            """.formatted("%s", messageKeyJson));
        ensureOk("GetDmDeliveryStatus", response);
        JsonNode payload = response.path("payload");
        return new RemoteDeliveryStatus(
                payload.path("messageKey").asText(messageKey),
                payload.path("known").asBoolean(false),
                payload.path("delivered").asBoolean(false)
        );
    }

    public RemoteDmBatch dmSyncBatch(
            String serverAddressRaw,
            String ownerLogin,
            long afterStoredAtMs,
            String afterMessageKey,
            int limit,
            int maxBytes,
            List<String> ackSyncIds
    ) throws Exception {
        return dmSyncBatch(null, serverAddressRaw, ownerLogin, afterStoredAtMs,
                afterMessageKey, limit, maxBytes, ackSyncIds);
    }

    public RemoteDmBatch dmSyncBatch(
            String targetServerLogin,
            String serverAddressRaw,
            String ownerLogin,
            long afterStoredAtMs,
            String afterMessageKey,
            int limit,
            int maxBytes,
            List<String> ackSyncIds
    ) throws Exception {
        try (RemoteSyncSession session = new RemoteSyncSession(targetServerLogin, serverAddressRaw)) {
            return dmSyncBatch(session, ownerLogin, afterStoredAtMs, afterMessageKey,
                    limit, maxBytes, ackSyncIds);
        }
    }

    public RemoteDmBatch dmSyncBatch(
            RemoteSyncSession session,
            String ownerLogin,
            long afterStoredAtMs,
            String afterMessageKey,
            int limit,
            int maxBytes,
            List<String> ackSyncIds
    ) throws Exception {
        String ownerLoginJson = MAPPER.writeValueAsString(ownerLogin);
        String afterMessageKeyJson = MAPPER.writeValueAsString(afterMessageKey == null ? "" : afterMessageKey);
        String ackSyncIdsJson = MAPPER.writeValueAsString(ackSyncIds == null ? List.of() : ackSyncIds);
        JsonNode response = session.send("""
            {
              "op":"DmSyncBatch",
              "requestId":%s,
              "payload":{
                "ownerLogin":%s,
                "afterStoredAtMs":%d,
                "afterMessageKey":%s,
                "limit":%d,
                "maxBytes":%d,
                "ackSyncIds":%s
              }
            }
            """.formatted("%s", ownerLoginJson, Math.max(0L, afterStoredAtMs), afterMessageKeyJson,
                    limit, maxBytes, ackSyncIdsJson));
        ensureOk("DmSyncBatch", response);

        JsonNode payload = response.path("payload");
        List<RemoteDmItem> items = new ArrayList<>();
        JsonNode arr = payload.path("items");
        if (arr.isArray()) {
            for (JsonNode item : arr) {
                List<String> blobs = new ArrayList<>();
                JsonNode blobsNode = item.path("blobsB64");
                if (blobsNode.isArray()) for (JsonNode blob : blobsNode) blobs.add(blob.asText(""));
                if (blobs.isEmpty() && !item.path("blobB64").asText("").isBlank()) {
                    blobs.add(item.path("blobB64").asText(""));
                }
                items.add(new RemoteDmItem(
                        item.path("syncId").asText(""),
                        item.path("primaryMessageKey").asText(item.path("messageKey").asText("")),
                        item.path("storedAtMs").asLong(0L),
                        blobs));
            }
        }
        return new RemoteDmBatch(
                payload.path("nextStoredAtMs").asLong(afterStoredAtMs),
                payload.path("nextMessageKey").asText(afterMessageKey == null ? "" : afterMessageKey),
                payload.path("hasMore").asBoolean(false),
                items
        );
    }

    public void deleteMessage(String serverAddressRaw, String blobB64) throws Exception {
        deleteMessage(null, serverAddressRaw, blobB64);
    }

    public void deleteMessage(String targetServerLogin, String serverAddressRaw, String blobB64) throws Exception {
        String blobJson = MAPPER.writeValueAsString(blobB64);
        JsonNode response = send(targetServerLogin, serverAddressRaw, """
            {
              "op":"DeleteMessage",
              "requestId":%s,
              "payload":{"blobB64":%s}
            }
            """.formatted("%s", blobJson));
        ensureOk("DeleteMessage", response);
    }

    public void deleteConversation(String serverAddressRaw, String blobB64) throws Exception {
        deleteConversation(null, serverAddressRaw, blobB64);
    }

    public void deleteConversation(String targetServerLogin, String serverAddressRaw, String blobB64) throws Exception {
        String blobJson = MAPPER.writeValueAsString(blobB64);
        JsonNode response = send(targetServerLogin, serverAddressRaw, """
            {
              "op":"DeleteConversation",
              "requestId":%s,
              "payload":{"blobB64":%s}
            }
            """.formatted("%s", blobJson));
        ensureOk("DeleteConversation", response);
    }

    private JsonNode send(String targetServerLogin, String serverAddressRaw, String jsonTemplate) throws Exception {
        return ServerConnectionPool.getInstance().request(
                targetServerLogin,
                serverAddressRaw,
                jsonTemplate,
                ServerConnectionPool.Priority.REALTIME);
    }

    private String toOptionalJsonField(String fieldName, String value) throws Exception {
        if (value == null || value.isBlank()) return "";
        return ",\n                \"" + fieldName + "\":" + MAPPER.writeValueAsString(value.trim());
    }

    private void ensureOk(String op, JsonNode response) {
        int status = response.path("status").asInt(500);
        if (status >= 200 && status < 300) return;
        String code = response.path("code").asText("");
        if (code.isBlank()) code = response.path("error").asText("");
        throw new IllegalStateException(op + " failed: status=" + status + " code=" + code);
    }

    public record RemoteDeliveryStatus(String messageKey, boolean known, boolean delivered) {}
    public record RemoteDmBatch(long nextStoredAtMs, String nextMessageKey, boolean hasMore, List<RemoteDmItem> items) {}
    public record RemoteDmItem(
            String syncId, String primaryMessageKey, long storedAtMs, List<String> blobsB64
    ) {}

}
