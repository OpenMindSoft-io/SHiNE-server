package sync.source;

public interface ConnectionListener {

    void onConnected(
            boolean firstConnection
    );

    void onDisconnected(
            Throwable cause
    );
}
