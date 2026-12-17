package server.sync;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Логический последовательный сеанс поверх общего постоянного WSS-пула.
 * close() больше не закрывает физическое соединение с сервером.
 */
public final class RemoteSyncSession implements AutoCloseable {
    private final String serverLogin;
    private final String serverAddress;

    /** Совместимый конструктор: при отсутствии логина пул использует адрес как ключ peer. */
    public RemoteSyncSession(String serverAddressRaw) throws Exception {
        this(null, serverAddressRaw);
    }

    public RemoteSyncSession(String serverLogin, String serverAddressRaw) {
        this.serverLogin = serverLogin;
        this.serverAddress = serverAddressRaw;
    }

    public synchronized JsonNode send(String jsonTemplate) throws Exception {
        return ServerConnectionPool.getInstance().request(
                serverLogin,
                serverAddress,
                jsonTemplate,
                ServerConnectionPool.Priority.NORMAL);
    }

    @Override
    public void close() {
        // Физическое соединение принадлежит ServerConnectionPool.
    }
}
