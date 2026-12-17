package server.logic.ws_protocol.JSON;

import java.util.Set;

/**
 * REMOTE-пользователь полностью авторизован криптографически, но этот сервер
 * не является его access server. Поэтому ему разрешён только минимальный набор
 * realtime/звонковых операций.
 */
public final class RemoteUserOperationPolicy {

    private static final Set<String> ALLOWED = Set.of(
            "Ping",
            "GetServerInfo",
            "GetCallIceConfig",
            "CallInviteBroadcast",
            "CallSignalToSession",
            "SendSignal",
            "CallDeliveryReport",
            "ClientErrorLog",
            "ClientDebugLog",
            "CloseActiveSession",
            "ResolveLoginForAuth",
            // Публичный read-only поиск доступен и REMOTE-сессии.
            "SearchChannels",
            "SearchUsers"
    );

    private RemoteUserOperationPolicy() {}

    public static boolean isAllowed(String op) {
        return op != null && ALLOWED.contains(op);
    }
}
