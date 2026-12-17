package server.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Клиент межсерверной доставки DM на единственный access-сервер получателя. */
public final class RemoteDmDeliveryClient {
    private static final ObjectMapper MAPPER = new ObjectMapper();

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
}
