package server.ws;

import server.keyrotation.KeyRotationRebuildScheduler;

import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.eclipse.jetty.websocket.server.config.JettyWebSocketServletContainerInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.archive.ArweaveBlockPublisherScheduler;
import server.archive.registration.FreeRegistrationApiBootstrap;
import server.archive.ArweaveBlockSyncScheduler;
import server.archive.BlockPublicationVerifierScheduler;
import server.debug.DebugApiConfigurator;
import server.files.DmFileApiConfigurator;
import server.files.PublicFileApiConfigurator;
import server.sync.PeriodicDmDeliveryService;
import server.sync.SolanaUsersSyncStartupService;
import server.sync.ServerConnectionPool;
import shine.db.DbController;
import utils.config.AppConfig;

import java.time.Duration;

/**
 * WsServer — поднимает Jetty WS на /ws.
 *
 * Пользовательские блоки хранятся в PostgreSQL; локальные .bch-файлы больше не используются.
 */
public final class WsServer {

    private static final Logger log = LoggerFactory.getLogger(WsServer.class);

    public static void main(String[] args) throws Exception {

        // ============================================================
        // 1.0) Сначала создаём полную runtime-схему SHiNE.
        // Solana sync использует ту же БД и создаёт собственные таблицы;
        // без этого порядка чистая БД ошибочно выглядит для runtime как legacy.
        // ============================================================
        ServerEnvironmentGuard.verifyConfiguration();
        DbController.getInstance(ServerEnvironmentGuard::verifyStoredRegistrationCertificate);
        ServerEnvironmentGuard.bindDatabase();

        // ============================================================
        // 1.1) Синхронизация пользовательских Solana PDA
        // ============================================================
        SolanaUsersSyncStartupService.startOrThrow();

        // ============================================================
        // 1) Настройки порта
        // ============================================================
        AppConfig config = AppConfig.getInstance();
        int port = 7070;
        try {
            String portStr = config.getParam("server.port");
            if (portStr != null && !portStr.isBlank()) {
                port = Integer.parseInt(portStr.trim());
            }
        } catch (Exception e) {
            log.info("Не удалось прочитать параметр server.port, используем порт по умолчанию {}", port);
        }

        // ANS-104: publish locally-created signed user blocks and discover blocks published by other servers.
        FreeRegistrationApiBootstrap.startOrThrow();
        ArweaveBlockPublisherScheduler.startOrLog();
        BlockPublicationVerifierScheduler.startOrLog();
        ArweaveBlockSyncScheduler.startOrLog();
        KeyRotationRebuildScheduler.startOrLog();

        // ============================================================
        // 2) Запуск Jetty WS
        // ============================================================
        Server server = new Server(port);

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");
        context.addServlet(new ServletHolder(new server.publichtml.PublicHtmlServlet(
                config.getBoolean("publicHtml.enabled", true))), "/SHiNE/*");
        server.setHandler(context);

        // Universal Solana HTTP JSON-RPC gateway
        context.addServlet(new ServletHolder(new SolanaRpcGateway()), "/solana-rpc");

        context.addServlet(new ServletHolder(new ServerStatusServlet()), "/status");
        context.addServlet(new ServletHolder(new ServerStatusServlet()), "/api/status");

        // HTTP debug API
        DebugApiConfigurator.register(context);

        // Зашифрованные вложения личных сообщений: PUT/GET /dm-files/{sha256-base58}
        DmFileApiConfigurator.register(context);

        // Публичные immutable-вложения каналов: PUT/GET/HEAD /files/{sha256-hex}.
        // В production GET/HEAD может перехватывать Caddy и отдавать файл прямо с диска.
        PublicFileApiConfigurator.register(context);

        // Инициализация контейнера WebSocket
        JettyWebSocketServletContainerInitializer.configure(context, (servletContext, wsContainer) -> {
            // Таймаут простоя соединения (Jetty 11 синтаксис)
            wsContainer.setIdleTimeout(Duration.ofMinutes(5));

            // Маппинг эндпоинта
            wsContainer.addMapping("/ws", (req, resp) -> new BlockchainWsEndpoint());
        });

        server.start();
        log.info("✅ WS сервер запущен на ws://localhost:{}/ws", port);
        ServerConnectionPool.getInstance().startOrLog();
        Runtime.getRuntime().addShutdownHook(new Thread(
                () -> { ServerConnectionPool.getInstance().close(); ArweaveBlockPublisherScheduler.close(); BlockPublicationVerifierScheduler.close(); ArweaveBlockSyncScheduler.close(); FreeRegistrationApiBootstrap.close(); },
                "server-connection-pool-shutdown"));
        PeriodicDmDeliveryService.startOrLog();
        server.join();
    }
}
