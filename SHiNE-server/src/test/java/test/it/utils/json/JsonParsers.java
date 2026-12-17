package test.it.utils.json;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

public final class JsonParsers {
    private JsonParsers(){}
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static int status(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            return root.has("status") ? root.get("status").asInt() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    public static String op(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            return root.has("op") && !root.get("op").isNull() ? root.get("op").asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String requestId(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            return root.has("requestId") && !root.get("requestId").isNull() ? root.get("requestId").asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static Boolean ok(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            return root.has("ok") ? root.get("ok").asBoolean() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String message(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            return root.has("message") && !root.get("message").isNull() ? root.get("message").asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean payloadIsObject(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            return payload != null && payload.isObject();
        } catch (Exception e) {
            return false;
        }
    }

    public static int payloadSize(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            return payload != null && payload.isObject() ? payload.size() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    public static String authNonce(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("authNonce")) return payload.get("authNonce").asText();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** nonce из SessionChallenge(v2) */
    public static String sessionNonce(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("nonce")) return payload.get("nonce").asText();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String sessionId(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("sessionId")) return payload.get("sessionId").asText();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    // оставляю для совместимости с другими тестами, но в IT_02(v2) больше не используется
    public static String sessionPwd(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("sessionPwd")) return payload.get("sessionPwd").asText();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String storagePwd(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("storagePwd")) return payload.get("storagePwd").asText();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static Long pingTs(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("ts")) return payload.get("ts").asLong();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String payloadText(String json, String field) {
        return getPayloadText(json, field);
    }

    public static Boolean payloadBoolean(String json, String field) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has(field) && !payload.get(field).isNull()) {
                return payload.get(field).asBoolean();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static List<String> sessionIds(String json) {
        List<String> res = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return res;
            JsonNode arr = payload.get("sessions");
            if (arr == null || !arr.isArray()) return res;

            for (JsonNode s : arr) {
                JsonNode id = s.get("sessionId");
                if (id != null && !id.isNull()) res.add(id.asText());
            }
        } catch (Exception ignored) {}
        return res;
    }

    public static String errorCode(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);

            if (root.has("error")) return root.get("error").asText();
            // поддержка старого формата (верхний уровень)
            if (root.has("errorCode")) return root.get("errorCode").asText();
            // поддержка нового формата (верхний уровень)
            if (root.has("code")) return root.get("code").asText();

            JsonNode payload = root.get("payload");
            if (payload != null) {
                // поддержка старого формата (внутри payload)
                if (payload.has("errorCode")) return payload.get("errorCode").asText();
                if (payload.has("error")) return payload.get("error").asText();
                // поддержка нового формата (внутри payload)
                if (payload.has("code")) return payload.get("code").asText();
            }
        } catch (Exception ignored) {}

        return null;
    }

    // ---------------- GetUser helpers ----------------

    public static Boolean exists(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has("exists")) return payload.get("exists").asBoolean();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String userLogin(String json) {
        return getPayloadText(json, "login");
    }

    public static String userBlockchainName(String json) {
        return getPayloadText(json, "blockchainName");
    }

    public static String userSolanaKey(String json) {
        return getPayloadText(json, "solanaKey");
    }

    public static String userBlockchainKey(String json) {
        return getPayloadText(json, "blockchainKey");
    }

    public static String userClientKey(String json) {
        return getPayloadText(json, "clientKey");
    }

    // ---------------- SearchUsers helpers ----------------

    public static List<String> searchLogins(String json) {
        List<String> res = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return res;

            JsonNode arr = payload.get("logins");
            if (arr == null || !arr.isArray()) return res;

            for (JsonNode x : arr) {
                if (x != null && !x.isNull()) res.add(x.asText());
            }
        } catch (Exception ignored) {}
        return res;
    }

    // ---------------- Friends helpers ----------------

    /** payload.login (канонический) */
    public static String friendsLogin(String json) {
        return getPayloadText(json, "login");
    }

    public static List<String> friendsOut(String json) {
        return getPayloadStringArray(json, "out_friends");
    }

    public static List<String> friendsIn(String json) {
        return getPayloadStringArray(json, "in_friends");
    }

    public static List<String> friendsMutual(String json) {
        return getPayloadStringArray(json, "mutual_friends");
    }

    private static List<String> getPayloadStringArray(String json, String field) {
        List<String> res = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return res;

            JsonNode arr = payload.get(field);
            if (arr == null || !arr.isArray()) return res;

            for (JsonNode x : arr) {
                if (x != null && !x.isNull()) res.add(x.asText());
            }
        } catch (Exception ignored) {}
        return res;
    }

    private static String getPayloadText(String json, String field) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload != null && payload.has(field) && !payload.get(field).isNull()) {
                return payload.get(field).asText();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static int payloadArraySize(String json, String field) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return -1;
            JsonNode arr = payload.get(field);
            if (arr == null || !arr.isArray()) return -1;
            return arr.size();
        } catch (Exception e) {
            return -1;
        }
    }

    public static int payloadNestedArraySize(String json, String objectField, String arrayField) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return -1;
            JsonNode obj = payload.get(objectField);
            if (obj == null || !obj.isObject()) return -1;
            JsonNode arr = obj.get(arrayField);
            if (arr == null || !arr.isArray()) return -1;
            return arr.size();
        } catch (Exception e) {
            return -1;
        }
    }

    public static String firstArrayItemText(String json, String arrayField, String field) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode payload = root.get("payload");
            if (payload == null) return null;
            JsonNode arr = payload.get(arrayField);
            if (arr == null || !arr.isArray() || arr.isEmpty()) return null;
            JsonNode item = arr.get(0);
            if (item == null || !item.has(field) || item.get(field).isNull()) return null;
            return item.get(field).asText();
        } catch (Exception e) {
            return null;
        }
    }
}
