package server.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import shine.db.entities.UserSettingEntry;

import java.util.ArrayList;
import java.util.List;

public final class RemoteUserSettingsSyncClient {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public void upsertUserSetting(
            String serverAddressRaw, UserSettingEntry entry, boolean syncDelivery
    ) throws Exception {
        upsertUserSetting(null, serverAddressRaw, entry, syncDelivery);
    }

    public void upsertUserSetting(
            String targetServerLogin, String serverAddressRaw, UserSettingEntry entry, boolean syncDelivery
    ) throws Exception {
        try (RemoteSyncSession session = new RemoteSyncSession(targetServerLogin, serverAddressRaw)) {
            upsertUserSetting(session, entry, syncDelivery);
        }
    }

    public void upsertUserSetting(RemoteSyncSession session, UserSettingEntry entry, boolean syncDelivery) throws Exception {
        JsonNode response = session.send("""
            {
              "op":"UpsertUserSetting",
              "requestId":%s,
              "payload":{
                "login":%s,
                "setting_type":%d,
                "setting_key":%s,
                "time_ms":%d,
                "value_text":%s,
                "value_num":%d,
                "client_key":%s,
                "signature":%s,
                "sync_delivery":%s
              }
            }
            """.formatted(
                "%s",
                MAPPER.writeValueAsString(entry.getLogin()),
                entry.getSettingType(),
                MAPPER.writeValueAsString(entry.getSettingKey()),
                entry.getTimeMs(),
                MAPPER.writeValueAsString(entry.getValueText() == null ? "" : entry.getValueText()),
                entry.getValueNum(),
                MAPPER.writeValueAsString(entry.getClientKey() == null ? "" : entry.getClientKey()),
                MAPPER.writeValueAsString(entry.getSignature() == null ? "" : entry.getSignature()),
                syncDelivery ? "true" : "false"
            ));
        ensureOk("UpsertUserSetting", response);
    }

    public RemoteUserSettingsBatch userSettingsSyncBatch(
            String serverAddressRaw,
            String ownerLogin,
            long afterTimeMs,
            String afterSettingKey,
            int limit,
            int maxBytes
    ) throws Exception {
        return userSettingsSyncBatch(null, serverAddressRaw, ownerLogin,
                afterTimeMs, afterSettingKey, limit, maxBytes);
    }

    public RemoteUserSettingsBatch userSettingsSyncBatch(
            String targetServerLogin,
            String serverAddressRaw,
            String ownerLogin,
            long afterTimeMs,
            String afterSettingKey,
            int limit,
            int maxBytes
    ) throws Exception {
        try (RemoteSyncSession session = new RemoteSyncSession(targetServerLogin, serverAddressRaw)) {
            return userSettingsSyncBatch(session, ownerLogin, afterTimeMs, afterSettingKey, limit, maxBytes);
        }
    }

    public RemoteUserSettingsBatch userSettingsSyncBatch(
            RemoteSyncSession session,
            String ownerLogin,
            long afterTimeMs,
            String afterSettingKey,
            int limit,
            int maxBytes
    ) throws Exception {
        JsonNode response = session.send("""
            {
              "op":"UserSettingsSyncBatch",
              "requestId":%s,
              "payload":{
                "ownerLogin":%s,
                "afterTimeMs":%d,
                "afterSettingKey":%s,
                "limit":%d,
                "maxBytes":%d
              }
            }
            """.formatted(
                "%s",
                MAPPER.writeValueAsString(ownerLogin),
                Math.max(0L, afterTimeMs),
                MAPPER.writeValueAsString(afterSettingKey == null ? "" : afterSettingKey),
                limit,
                maxBytes
            ));
        ensureOk("UserSettingsSyncBatch", response);

        JsonNode payload = response.path("payload");
        List<RemoteUserSettingsItem> items = new ArrayList<>();
        JsonNode arr = payload.path("items");
        if (arr.isArray()) {
            for (JsonNode item : arr) {
                items.add(new RemoteUserSettingsItem(
                        item.path("login").asText(""),
                        item.path("setting_type").asInt(0),
                        item.path("setting_key").asText(""),
                        item.path("time_ms").asLong(0L),
                        item.path("value_text").asText(""),
                        item.path("value_num").asLong(0L),
                        item.path("client_key").asText(""),
                        item.path("signature").asText("")
                ));
            }
        }
        return new RemoteUserSettingsBatch(
                payload.path("nextTimeMs").asLong(afterTimeMs),
                payload.path("nextSettingKey").asText(afterSettingKey == null ? "" : afterSettingKey),
                payload.path("hasMore").asBoolean(false),
                items
        );
    }

    private void ensureOk(String op, JsonNode response) {
        int status = response.path("status").asInt(500);
        if (status >= 200 && status < 300) return;
        String code = response.path("code").asText("");
        if (code.isBlank()) code = response.path("error").asText("");
        throw new IllegalStateException(op + " failed: status=" + status + " code=" + code);
    }

    public record RemoteUserSettingsBatch(
            long nextTimeMs,
            String nextSettingKey,
            boolean hasMore,
            List<RemoteUserSettingsItem> items
    ) {}

    public record RemoteUserSettingsItem(
            String login,
            int settingType,
            String settingKey,
            long timeMs,
            String valueText,
            long valueNum,
            String clientKey,
            String signature
    ) {}

}
