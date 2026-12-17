package sync.source.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sync.model.ProgramAccountUpdate;
import sync.source.AccountUpdateListener;
import sync.source.ConnectionListener;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class SolanaWebSocketClient
        extends WebSocketListener
        implements AutoCloseable {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SolanaWebSocketClient.class
            );

    private final String websocketUrl;
    private final String programId;
    private final String commitment;

    private final ObjectMapper mapper =
            new ObjectMapper();

    private final OkHttpClient httpClient;

    private final ScheduledExecutorService scheduler;

    private final AtomicBoolean closed =
            new AtomicBoolean(false);

    private final AtomicInteger reconnectAttempt =
            new AtomicInteger(0);

    private final AtomicBoolean everSubscribed =
            new AtomicBoolean(false);

    private volatile WebSocket webSocket;

    private volatile AccountUpdateListener
            accountUpdateListener;

    private volatile ConnectionListener
            connectionListener;

    public SolanaWebSocketClient(
            String websocketUrl,
            String programId,
            String commitment
    ) {
        this.websocketUrl = websocketUrl;
        this.programId = programId;
        this.commitment = commitment;

        this.httpClient =
                new OkHttpClient.Builder()
                        .readTimeout(
                                Duration.ZERO
                        )
                        .pingInterval(
                                Duration.ofSeconds(20)
                        )
                        .build();

        this.scheduler =
                Executors
                        .newSingleThreadScheduledExecutor(
                                runnable -> {

                                    Thread thread =
                                            new Thread(
                                                    runnable,
                                                    "solana-rpc-reconnect"
                                            );

                                    thread.setDaemon(
                                            true
                                    );

                                    return thread;
                                }
                        );
    }

    public void start(
            AccountUpdateListener accountUpdateListener,
            ConnectionListener connectionListener
    ) {

        this.accountUpdateListener =
                accountUpdateListener;

        this.connectionListener =
                connectionListener;

        connect();
    }

    private void connect() {

        if (closed.get()) {
            return;
        }

        log.info(
                "Connecting to Solana WebSocket: {}",
                websocketUrl
        );

        Request request =
                new Request.Builder()
                        .url(
                                websocketUrl
                        )
                        .build();

        this.webSocket =
                httpClient.newWebSocket(
                        request,
                        this
                );
    }

    @Override
    public void onOpen(
            WebSocket webSocket,
            Response response
    ) {

        reconnectAttempt.set(
                0
        );

        log.info(
                "WebSocket connected"
        );

        sendProgramSubscribe(
                webSocket
        );
    }

    private void sendProgramSubscribe(
            WebSocket webSocket
    ) {

        try {

            Map<String, Object> request =
                    Map.of(
                            "jsonrpc",
                            "2.0",
                            "id",
                            1,
                            "method",
                            "programSubscribe",
                            "params",
                            List.of(
                                    programId,
                                    Map.of(
                                            "encoding",
                                            "base64",
                                            "commitment",
                                            commitment
                                    )
                            )
                    );

            String payload =
                    mapper.writeValueAsString(
                            request
                    );

            if (!webSocket.send(
                    payload
            )) {
                throw new IllegalStateException(
                        "WebSocket rejected subscription request"
                );
            }

            log.info(
                    "Subscription request sent for program: {}",
                    programId
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to send subscription request",
                    exception
            );

            webSocket.cancel();
        }
    }

    @Override
    public void onMessage(
            WebSocket webSocket,
            String text
    ) {

        try {

            JsonNode root =
                    mapper.readTree(
                            text
                    );

            if (
                    root.has("id")
                            && root.has("result")
                            && root.get("id").asInt() == 1
            ) {

                log.info(
                        "Subscribed successfully. subscriptionId={}",
                        root.get("result").asText()
                );

                boolean firstConnection =
                        everSubscribed
                                .compareAndSet(
                                        false,
                                        true
                                );

                ConnectionListener listener =
                        connectionListener;

                if (listener != null) {
                    listener.onConnected(
                            firstConnection
                    );
                }

                return;
            }

            if (root.has("error")) {

                log.error(
                        "Solana websocket RPC error: {}",
                        root.get("error")
                );

                return;
            }

            if (!"programNotification"
                    .equals(
                            root
                                    .path("method")
                                    .asText()
                    )) {
                return;
            }

            ProgramAccountUpdate update =
                    parseProgramNotification(
                            root
                    );

            log.debug(
                    "Account update. address={} slot={} base64Chars={}",
                    update.address(),
                    update.slot(),
                    update.dataBase64().length()
            );

            AccountUpdateListener listener =
                    accountUpdateListener;

            if (listener != null) {
                listener.onAccountUpdate(
                        update
                );
            }

        } catch (Exception exception) {

            log.error(
                    "Failed to process WebSocket message. raw={}",
                    text,
                    exception
            );
        }
    }

    private ProgramAccountUpdate parseProgramNotification(
            JsonNode root
    ) {

        JsonNode result =
                root
                        .path("params")
                        .path("result");

        JsonNode context =
                result.path("context");

        JsonNode value =
                result.path("value");

        JsonNode account =
                value.path("account");

        JsonNode data =
                account.path("data");

        if (!data.isArray()
                || data.isEmpty()) {
            throw new IllegalArgumentException(
                    "Unexpected account.data format"
            );
        }

        return new ProgramAccountUpdate(
                requiredText(
                        value,
                        "pubkey"
                ),
                requiredText(
                        account,
                        "owner"
                ),
                requiredLong(
                        account,
                        "lamports"
                ),
                requiredLong(
                        context,
                        "slot"
                ),
                data.get(0).asText(),
                account.path(
                        "executable"
                ).asBoolean(false),
                account.hasNonNull(
                        "rentEpoch"
                )
                        ? account
                        .get("rentEpoch")
                        .asLong()
                        : null
        );
    }

    private String requiredText(
            JsonNode node,
            String field
    ) {

        JsonNode value =
                node.get(field);

        if (value == null
                || value.isNull()
                || value.asText().isBlank()) {
            throw new IllegalArgumentException(
                    "Missing field: "
                            + field
            );
        }

        return value.asText();
    }

    private long requiredLong(
            JsonNode node,
            String field
    ) {

        JsonNode value =
                node.get(field);

        if (value == null
                || !value.isNumber()) {
            throw new IllegalArgumentException(
                    "Missing numeric field: "
                            + field
            );
        }

        return value.asLong();
    }

    @Override
    public void onClosed(
            WebSocket webSocket,
            int code,
            String reason
    ) {

        log.warn(
                "WebSocket closed. code={} reason={}",
                code,
                reason
        );

        notifyDisconnected(
                new IllegalStateException(
                        "WebSocket closed: "
                                + reason
                )
        );

        scheduleReconnect();
    }

    @Override
    public void onFailure(
            WebSocket webSocket,
            Throwable throwable,
            Response response
    ) {

        log.error(
                "WebSocket failure",
                throwable
        );

        if (response != null) {
            log.error(
                    "WebSocket HTTP status: {}",
                    response.code()
            );
        }

        notifyDisconnected(
                throwable
        );

        scheduleReconnect();
    }

    private void notifyDisconnected(
            Throwable cause
    ) {

        ConnectionListener listener =
                connectionListener;

        if (listener != null) {

            try {
                listener.onDisconnected(
                        cause
                );
            } catch (Exception exception) {
                log.error(
                        "Connection listener failed",
                        exception
                );
            }
        }
    }

    private void scheduleReconnect() {

        if (closed.get()) {
            return;
        }

        int attempt =
                reconnectAttempt
                        .incrementAndGet();

        long delaySeconds =
                switch (
                        Math.min(
                                attempt,
                                5
                        )
                ) {
                    case 1 -> 1;
                    case 2 -> 2;
                    case 3 -> 5;
                    case 4 -> 10;
                    default -> 30;
                };

        log.warn(
                "Reconnect scheduled in {} seconds (attempt {})",
                delaySeconds,
                attempt
        );

        scheduler.schedule(
                this::connect,
                delaySeconds,
                TimeUnit.SECONDS
        );
    }

    public void stop() {
        close();
    }

    @Override
    public void close() {

        if (!closed.compareAndSet(
                false,
                true
        )) {
            return;
        }

        WebSocket socket =
                this.webSocket;

        if (socket != null) {
            socket.close(
                    1000,
                    "Application shutdown"
            );
        }

        scheduler.shutdownNow();

        httpClient
                .dispatcher()
                .executorService()
                .shutdown();

        httpClient
                .connectionPool()
                .evictAll();
    }
}
